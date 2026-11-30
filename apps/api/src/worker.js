/**
 * Sanzar API — Cloudflare Worker.
 *
 * Bindings (wrangler.toml / dashboard):
 *   DB                   D1 database
 *   LOGTO_ISSUER         Logto OIDC issuer (e.g. https://your-tenant.logto.app/oidc)
 *   LOGTO_JWKS_URL       Logto JWKS endpoint (e.g. https://your-tenant.logto.app/oidc/jwks)
 *   LOGTO_AUTH_MODE      userinfo for opaque tokens, jwt for API-resource tokens
 *   SUPER_ADMIN_EMAILS   comma-separated verified emails promoted to super_admin
 *   ALLOWED_ORIGINS      comma-separated CORS origins
 *   APP_ENV              dev | staging | production
 *
 * Security model: every request except /v1/health and /v1/public/* needs a
 * valid Logto API access token. Roles are stored server-side in users.role and
 * checked here — the client can never grant itself permissions.
 */
import { MIGRATIONS } from './schema.js';
import { routeFeatures, serveCommunityMedia } from './features.js';
import { routeAdmin } from './admin.js';
import { searchDictionary, getDictionaryEntryDetails, handleDictionaryTts, routeDictionaryPublic, routeDictionaryAuth } from './dictionary.js';
import { SUPPORTED_UI_LOCALES } from './languages.js';

const ROLE_RANK = { student: 0, moderator: 1, teacher: 2, content_admin: 3, admin: 4, super_admin: 5 };
const DEFAULT_LOGTO_ISSUER = '';
const DEFAULT_LOGTO_JWKS_URL = '';
const DEFAULT_LOGTO_AUDIENCES = '';
const RATE = { default: [120, 60], write: [30, 60], admin: [300, 60] }; // [requests, seconds]

/* ============================== utilities ============================== */
export class HttpError extends Error {
  constructor(status, code, message) { super(message); this.status = status; this.code = code; }
}
export const now = () => Date.now();
export const newId = (p) => `${p}_${crypto.randomUUID().replace(/-/g, '').slice(0, 20)}`;
export const json = (data, status = 200, headers = {}) => new Response(JSON.stringify(data), { status, headers: { 'content-type': 'application/json; charset=utf-8', ...headers } });
const b64urlToBytes = (s) => Uint8Array.from(atob(s.replace(/-/g, '+').replace(/_/g, '/').padEnd(Math.ceil(s.length / 4) * 4, '=')), (c) => c.charCodeAt(0));
const b64urlJson = (s) => JSON.parse(new TextDecoder().decode(b64urlToBytes(s)));

export function str(v, { max = 200, min = 0, field = 'value' } = {}) {
  if (typeof v !== 'string') throw new HttpError(400, 'invalid-argument', `${field} must be text`);
  const t = v.trim();
  if (t.length < min || t.length > max) throw new HttpError(400, 'invalid-argument', `${field} must be ${min}–${max} characters`);
  return t;
}
export async function body(req, maxBytes = 1_000_000) {
  const len = Number(req.headers.get('content-length') || 0);
  if (len > maxBytes) throw new HttpError(413, 'payload-too-large', 'Request body is too large');
  const text = await req.text();
  if (text.length > maxBytes) throw new HttpError(413, 'payload-too-large', 'Request body is too large');
  try { return text ? JSON.parse(text) : {}; } catch { throw new HttpError(400, 'invalid-argument', 'Body must be JSON'); }
}

/** Splits migration SQL into single statements (D1 batch runs one statement per prepare). */
export function splitSql(sql) {
  return sql.split('\n').filter((l) => !l.trim().startsWith('--')).join('\n')
    .split(/;\s*(?:\n|$)/).map((s) => s.trim()).filter(Boolean);
}

/* ============================== auth ============================== */
let jwkCache = { url: null, keys: null, exp: 0 };
const cryptoKeyCache = new Map();
async function getJwks(fetcher, jwksUrl) {
  if (jwkCache.keys && jwkCache.url === jwksUrl && jwkCache.exp > now()) return jwkCache.keys;
  const res = await fetcher(jwksUrl);
  if (!res.ok) throw new HttpError(503, 'unavailable', 'Could not load sign-in keys');
  const maxAge = Number((res.headers.get('cache-control') || '').match(/max-age=(\d+)/)?.[1] || 3600);
  const { keys } = await res.json();
  jwkCache = { url: jwksUrl, keys, exp: now() + Math.min(maxAge, 21600) * 1000 };
  cryptoKeyCache.clear();
  return keys;
}
export function _resetJwkCache() { jwkCache = { url: null, keys: null, exp: 0 }; cryptoKeyCache.clear(); }

const ALG_PARAMS = {
  ES384: { importAlg: { name: 'ECDSA', namedCurve: 'P-384' }, verifyAlg: { name: 'ECDSA', hash: 'SHA-384' } },
  ES256: { importAlg: { name: 'ECDSA', namedCurve: 'P-256' }, verifyAlg: { name: 'ECDSA', hash: 'SHA-256' } },
  RS256: { importAlg: { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, verifyAlg: { name: 'RSASSA-PKCS1-v1_5' } },
};

/** Verifies a Logto API access token (ES384 / ES256 / RS256) via JWKS. */
export async function verifyLogtoToken(
  token,
  { issuer = DEFAULT_LOGTO_ISSUER, jwksUrl = DEFAULT_LOGTO_JWKS_URL, audience = DEFAULT_LOGTO_AUDIENCES } = {},
  { fetcher = fetch, nowSec = Math.floor(now() / 1000) } = {},
) {
  const parts = String(token || '').split('.');
  if (parts.length !== 3) throw new HttpError(401, 'unauthenticated', 'Missing or malformed token');
  let header, payload;
  try { header = b64urlJson(parts[0]); payload = b64urlJson(parts[1]); } catch { throw new HttpError(401, 'unauthenticated', 'Malformed token'); }
  const algSpec = ALG_PARAMS[header.alg];
  if (!algSpec || !header.kid) throw new HttpError(401, 'unauthenticated', 'Unsupported token');
  let keys = await getJwks(fetcher, jwksUrl);
  let jwk = keys.find((k) => k.kid === header.kid);
  if (!jwk) {
    _resetJwkCache();
    keys = await getJwks(fetcher, jwksUrl);
    jwk = keys.find((k) => k.kid === header.kid);
  }
  if (!jwk) throw new HttpError(401, 'unauthenticated', 'Unknown signing key');
  const cacheKey = `${jwksUrl}:${header.alg}:${header.kid}`;
  let key = cryptoKeyCache.get(cacheKey);
  if (!key) {
    const keyData = jwk.kty === 'EC'
      ? { kty: jwk.kty, crv: jwk.crv, x: jwk.x, y: jwk.y, ext: true }
      : { kty: jwk.kty, n: jwk.n, e: jwk.e, alg: header.alg, ext: true };
    key = await crypto.subtle.importKey('jwk', keyData, algSpec.importAlg, false, ['verify']);
    cryptoKeyCache.set(cacheKey, key);
  }
  const ok = await crypto.subtle.verify(algSpec.verifyAlg, key, b64urlToBytes(parts[2]), new TextEncoder().encode(`${parts[0]}.${parts[1]}`));
  if (!ok) throw new HttpError(401, 'unauthenticated', 'Invalid token signature');
  const skew = 300;
  const allowedAuds = Array.isArray(audience)
    ? audience
    : String(audience || '').split(',').map((s) => s.trim()).filter(Boolean);
  const tokenAuds = Array.isArray(payload.aud) ? payload.aud : [payload.aud];
  const audMatch = tokenAuds.some((a) => allowedAuds.includes(a));
  if (!audMatch) throw new HttpError(401, 'unauthenticated', 'Token is for another app');
  if (payload.iss !== issuer) throw new HttpError(401, 'unauthenticated', 'Wrong token issuer');
  if (!payload.sub || typeof payload.sub !== 'string' || payload.sub.length > 128) throw new HttpError(401, 'unauthenticated', 'Invalid subject');
  if (typeof payload.exp !== 'number' || payload.exp + skew < nowSec) throw new HttpError(401, 'unauthenticated', 'Token expired');
  if (typeof payload.iat !== 'number' || payload.iat - skew > nowSec) throw new HttpError(401, 'unauthenticated', 'Token issued in the future');
  return {
    uid: payload.sub,
    email: typeof payload.email === 'string' ? payload.email : null,
    emailVerified: payload.email_verified === true,
    name: typeof payload.name === 'string' ? payload.name : null,
    picture: typeof payload.picture === 'string' ? payload.picture : null,
  };
}

/** Validates Logto's opaque OIDC access token through its UserInfo endpoint. */
export async function verifyLogtoUserInfoToken(
  token,
  { issuer = DEFAULT_LOGTO_ISSUER } = {},
  { fetcher = fetch } = {},
) {
  let response;
  try {
    response = await fetcher(`${String(issuer).replace(/\/+$/, '')}/me`, {
      headers: { Authorization: `Bearer ${token}` },
    });
  } catch {
    throw new HttpError(503, 'unavailable', 'Could not verify sign-in token');
  }
  if (response.status === 401 || response.status === 403) {
    throw new HttpError(401, 'unauthenticated', 'Invalid or expired token');
  }
  if (!response.ok) throw new HttpError(503, 'unavailable', 'Could not verify sign-in token');

  let profile;
  try {
    profile = await response.json();
  } catch {
    throw new HttpError(503, 'unavailable', 'Sign-in provider returned an invalid response');
  }
  if (!profile || typeof profile.sub !== 'string' || !profile.sub || profile.sub.length > 128) {
    throw new HttpError(401, 'unauthenticated', 'Invalid sign-in profile');
  }

  return {
    uid: profile.sub,
    email: typeof profile.email === 'string' ? profile.email : null,
    emailVerified: profile.email_verified === true,
    name: typeof profile.name === 'string' ? profile.name : null,
    picture: typeof profile.picture === 'string' ? profile.picture : null,
  };
}

/**
 * Atomically re-links an existing user row (e.g. from a previous auth provider)
 * to a new verified Logto uid while preserving all profile fields, roles, and child records.
 */
async function migrateUserUid(env, oldUser, claims, isOwner, t) {
  const oldUid = oldUser.uid;
  const newUid = claims.uid;
  const nextRole = isOwner ? 'super_admin' : oldUser.role;
  const nextDisplayName = oldUser.display_name || (claims.name || (claims.email || 'Student').split('@')[0]).slice(0, 60);
  const nextPhoto = oldUser.photo_url || claims.picture || null;
  const tempEmail = `migrating+${oldUid}+${t}@invalid.local`;

  await env.DB.batch([
    env.DB.prepare('UPDATE users SET email = ? WHERE uid = ?').bind(tempEmail, oldUid),
    env.DB.prepare(`INSERT INTO users (
      uid, email, display_name, role, level_id, locale, profile_visibility, photo_url,
      grp, institution, blocked, created_at, last_seen_at, email_verified, updated_at, birth_year, settings_json
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`).bind(
      newUid,
      claims.email,
      nextDisplayName,
      nextRole,
      oldUser.level_id ?? null,
      oldUser.locale || 'bn',
      oldUser.profile_visibility || 'private',
      nextPhoto,
      oldUser.grp ?? null,
      oldUser.institution ?? null,
      oldUser.blocked ? 1 : 0,
      oldUser.created_at ?? t,
      t,
      1,
      t,
      oldUser.birth_year ?? null,
      oldUser.settings_json ?? '{}',
    ),
    env.DB.prepare('UPDATE attempts SET uid = ? WHERE uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE study_events SET uid = ? WHERE uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE daily_stats SET uid = ? WHERE uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE daily_subject_stats SET uid = ? WHERE uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE completions SET uid = ? WHERE uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE xp_ledger SET uid = ? WHERE uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE achievements SET uid = ? WHERE uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE notifications SET uid = ? WHERE uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE group_members SET uid = ? WHERE uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE posts SET author_uid = ? WHERE author_uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE post_likes SET uid = ? WHERE uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE poll_votes SET uid = ? WHERE uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE comments SET author_uid = ? WHERE author_uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE follows SET follower_uid = ? WHERE follower_uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE follows SET followee_uid = ? WHERE followee_uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE blocks SET uid = ? WHERE uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE blocks SET blocked_uid = ? WHERE blocked_uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE reports SET reporter_uid = ? WHERE reporter_uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE reports SET resolved_by = ? WHERE resolved_by = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE sync_operations SET uid = ? WHERE uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE saved_vocabulary SET user_id = ? WHERE user_id = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE translation_history SET user_id = ? WHERE user_id = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE audit_logs SET actor_uid = ? WHERE actor_uid = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE announcements SET created_by = ? WHERE created_by = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE config SET updated_by = ? WHERE updated_by = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE resource_versions SET created_by = ? WHERE created_by = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE note_versions SET created_by = ? WHERE created_by = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE question_versions SET created_by = ? WHERE created_by = ?').bind(newUid, oldUid),
    env.DB.prepare('UPDATE dictionary_entries SET created_by = ? WHERE created_by = ?').bind(newUid, oldUid),
    env.DB.prepare('DELETE FROM users WHERE uid = ?').bind(oldUid),
  ]);
  return env.DB.prepare('SELECT * FROM users WHERE uid = ?').bind(newUid).first();
}

/** Loads or creates the user row; promotes configured owner emails to super_admin. */
async function loadUser(env, claims, execCtx = null) {
  const t = now();
  const owners = String(env.SUPER_ADMIN_EMAILS || '').toLowerCase().split(',').map((s) => s.trim()).filter(Boolean);
  const isOwner = claims.emailVerified && claims.email && owners.includes(claims.email.toLowerCase());
  let u = await env.DB.prepare('SELECT * FROM users WHERE uid = ?').bind(claims.uid).first();

  if (!u && claims.email) {
    const existingByEmail = await env.DB.prepare(
      'SELECT * FROM users WHERE lower(email) = lower(?) AND uid != ? LIMIT 1',
    ).bind(claims.email, claims.uid).first();
    if (existingByEmail) {
      if (!claims.emailVerified) {
        throw new HttpError(409, 'email-already-in-use', 'An account already exists for this email');
      }
      try {
        return await migrateUserUid(env, existingByEmail, claims, isOwner, t);
      } catch (e) {
        const raced = await env.DB.prepare('SELECT * FROM users WHERE uid = ?').bind(claims.uid).first();
        if (raced) return raced;
        throw e;
      }
    }
  } else if (u && claims.email && claims.email.toLowerCase() !== String(u.email || '').toLowerCase()) {
    const duplicate = await env.DB.prepare(
      'SELECT uid FROM users WHERE lower(email) = lower(?) AND uid != ? LIMIT 1',
    ).bind(claims.email, claims.uid).first();
    if (duplicate) throw new HttpError(409, 'email-already-in-use', 'An account already exists for this email');
  }

  if (!u) {
    try {
      await env.DB.prepare(`INSERT INTO users (uid, email, email_verified, display_name, photo_url, role, profile_visibility, created_at, updated_at, last_seen_at)
        VALUES (?, ?, ?, ?, ?, ?, 'private', ?, ?, ?)`).bind(claims.uid, claims.email, claims.emailVerified ? 1 : 0,
        (claims.name || (claims.email || 'Student').split('@')[0]).slice(0, 60), claims.picture, isOwner ? 'super_admin' : 'student', t, t, t).run();
    } catch (e) {
      const raced = await env.DB.prepare('SELECT * FROM users WHERE uid = ?').bind(claims.uid).first();
      if (raced) return raced;
      throw e;
    }
    u = await env.DB.prepare('SELECT * FROM users WHERE uid = ?').bind(claims.uid).first();
  } else {
    const patch = [];
    if (isOwner && u.role !== 'super_admin') patch.push(['role', 'super_admin']);
    if ((u.email_verified ? 1 : 0) !== (claims.emailVerified ? 1 : 0)) patch.push(['email_verified', claims.emailVerified ? 1 : 0]);
    if (claims.email && claims.email !== u.email) patch.push(['email', claims.email]);
    if (!u.last_seen_at || t - u.last_seen_at > 5 * 60_000) patch.push(['last_seen_at', t]);
    if (patch.length) {
      const onlyLastSeen = patch.length === 1 && patch[0][0] === 'last_seen_at';
      const runUpdate = async () => {
        try {
          await env.DB.prepare(`UPDATE users SET ${patch.map(([k]) => `${k} = ?`).join(', ')} WHERE uid = ?`).bind(...patch.map(([, v]) => v), u.uid).run();
        } catch (e) {
          console.warn('Non-fatal user metadata update failed:', e?.message || e);
        }
      };
      for (const [k, v] of patch) u[k] = v;
      if (onlyLastSeen && execCtx && typeof execCtx.waitUntil === 'function') {
        execCtx.waitUntil(runUpdate());
      } else {
        await runUpdate();
      }
    }
  }
  return u;
}

export function requireRole(user, role) {
  if (!user) throw new HttpError(401, 'unauthenticated', 'Sign in required');
  if ((ROLE_RANK[user.role] ?? -1) < ROLE_RANK[role]) throw new HttpError(403, 'permission-denied', 'You do not have permission for this action');
}

/* ============================== rate limiting ============================== */
const memRateBuckets = new Map();
function memoryRateLimit(key, [limit, windowSec]) {
  const t = now();
  const windowStart = Math.floor(t / (windowSec * 1000)) * windowSec * 1000;
  if (memRateBuckets.size > 5000) {
    for (const [k, v] of memRateBuckets) {
      if (v.windowStart < windowStart) memRateBuckets.delete(k);
    }
  }
  const cur = memRateBuckets.get(key);
  const count = cur && cur.windowStart === windowStart ? cur.count + 1 : 1;
  memRateBuckets.set(key, { windowStart, count });
  if (count > limit) {
    const retry = Math.ceil((windowStart + windowSec * 1000 - t) / 1000);
    const e = new HttpError(429, 'resource-exhausted', 'Too many requests. Please slow down.');
    e.retryAfter = retry;
    throw e;
  }
}
export async function rateLimit(env, key, [limit, windowSec]) {
  const t = now();
  const windowStart = Math.floor(t / (windowSec * 1000)) * windowSec * 1000;
  let row;
  try {
    row = await env.DB.prepare(`INSERT INTO rate_limits (bucket, window_start, count) VALUES (?, ?, 1)
      ON CONFLICT(bucket) DO UPDATE SET count = CASE WHEN window_start = excluded.window_start THEN count + 1 ELSE 1 END,
      window_start = excluded.window_start RETURNING count`).bind(key, windowStart).first();
  } catch (e) {
    console.warn('Rate limit write skipped:', e?.message || e);
    return;
  }
  if (row && row.count > limit) {
    const retry = Math.ceil((windowStart + windowSec * 1000 - t) / 1000);
    const e = new HttpError(429, 'resource-exhausted', 'Too many requests. Please slow down.');
    e.retryAfter = retry;
    throw e;
  }
}

/* ============================== audit ============================== */
export async function audit(env, ctx, action, target, detail = {}) {
  await env.DB.prepare(`INSERT INTO audit_logs (id, actor_uid, actor_email, actor_role, action, target, detail_json, ip, created_at)
    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`).bind(newId('al'), ctx.user?.uid || null, ctx.user?.email || null, ctx.user?.role || null,
    action, String(target || '').slice(0, 300), JSON.stringify(detail).slice(0, 4000), ctx.ip, now()).run();
}

/* ============================== migrations ============================== */
export async function migrate(env) {
  const applied = new Set();
  try {
    const r = await env.DB.prepare('SELECT id FROM schema_migrations').all();
    r.results.forEach((x) => applied.add(x.id));
  } catch { /* table does not exist yet */ }
  const done = [];
  for (const m of MIGRATIONS) {
    if (applied.has(m.id)) continue;
    const stmts = splitSql(m.sql).map((s) => env.DB.prepare(s));
    stmts.push(env.DB.prepare('INSERT INTO schema_migrations (id, applied_at) VALUES (?, ?)').bind(m.id, now()));
    await env.DB.batch(stmts);
    done.push(m.id);
  }
  return { applied: done, total: MIGRATIONS.length };
}

/* ============================== handlers ============================== */
const PROFILE_FIELDS = ['uid', 'email', 'email_verified', 'display_name', 'photo_url', 'level_id', 'grp', 'institution', 'locale', 'role', 'blocked', 'profile_visibility', 'created_at'];
const pick = (o, keys) => Object.fromEntries(keys.filter((k) => k in o).map((k) => [k, o[k]]));
const LEVELS = new Set(['zh', 'en']);
const LOCALES = SUPPORTED_UI_LOCALES;

function parseSettings(raw) {
  if (typeof raw !== 'string' || !raw) return {};
  try {
    const parsed = JSON.parse(raw);
    return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {};
  } catch {
    return {};
  }
}

export function shapeProfile(u) {
  if (!u) return u;
  const settings = parseSettings(u.settings_json);
  return {
    ...pick(u, PROFILE_FIELDS),
    onboarding_completed: settings.onboarding_completed === true,
  };
}

export function driveThumbFromUrl(rawUrl) {
  if (typeof rawUrl !== 'string' || !rawUrl.trim()) return null;
  try {
    const u = new URL(rawUrl.trim());
    const host = u.hostname.toLowerCase();
    if (host === 'drive.google.com') {
      const m = u.pathname.match(/\/file\/d\/([^/]+)/);
      const id = m?.[1] || u.searchParams.get('id');
      if (id && /^[\w-]{10,120}$/.test(id)) return `https://drive.google.com/thumbnail?id=${id}&sz=w800`;
    }
    if (host === 'docs.google.com' && u.pathname.startsWith('/presentation/d/')) {
      const id = u.pathname.split('/').filter(Boolean)[2];
      if (id && /^[\w-]{10,120}$/.test(id)) return `https://drive.google.com/thumbnail?id=${id}&sz=w800`;
    }
  } catch { /* ignore invalid URL */ }
  return null;
}

export async function getConfig(env) {
  const rows = (await env.DB.prepare('SELECT key, value_json FROM config').all()).results;
  return Object.fromEntries(rows.map((r) => [r.key, JSON.parse(r.value_json)]));
}

/** Full catalog in one response, with short-TTL isolate cache + ETag so unchanged catalogs cost zero D1 reads. */
const CATALOG_TTL_MS = 30_000;
const catalogCache = new WeakMap();

export function invalidateCatalogCache(env) {
  if (env?.DB) catalogCache.delete(env.DB);
}

async function catalog(env, req) {
  const cached = env?.DB ? catalogCache.get(env.DB) : null;
  if (cached && cached.expiresAt > now()) {
    if (req.headers.get('if-none-match') === cached.etag) {
      return new Response(null, { status: 304, headers: { etag: cached.etag, 'cache-control': 'private, no-cache' } });
    }
    return new Response(cached.text, { headers: { 'content-type': 'application/json; charset=utf-8', etag: cached.etag, 'cache-control': 'private, no-cache' } });
  }

  const [levels, subjects, books, bookLevels, chapters, resources, versions, videos, notes, qaRows, questions, exams, ann, cfg] = await env.DB.batch([
    env.DB.prepare('SELECT * FROM levels ORDER BY sort'),
    env.DB.prepare('SELECT * FROM subjects ORDER BY sort'),
    env.DB.prepare("SELECT * FROM books WHERE status = 'published' ORDER BY sort"),
    env.DB.prepare('SELECT * FROM book_levels'),
    env.DB.prepare("SELECT c.* FROM chapters c JOIN books b ON b.id = c.book_id WHERE c.status = 'published' AND b.status = 'published' ORDER BY c.book_id, c.sort, c.number"),
    env.DB.prepare("SELECT * FROM resources WHERE status = 'published' ORDER BY chapter_id, sort"),
    env.DB.prepare('SELECT rv.resource_id, rv.url FROM resource_versions rv JOIN resources r ON r.id = rv.resource_id AND r.current_version = rv.version'),
    env.DB.prepare('SELECT * FROM video_assets'),
    env.DB.prepare('SELECT n.chapter_id, nv.sections_json FROM notes n JOIN note_versions nv ON nv.chapter_id = n.chapter_id AND nv.version = n.current_version'),
    env.DB.prepare("SELECT id, chapter_id, question, answer, sort FROM chapter_qa WHERE status = 'published' ORDER BY chapter_id, sort ASC, created_at ASC"),
    env.DB.prepare("SELECT chapter_id, COUNT(*) AS n FROM questions WHERE status = 'published' GROUP BY chapter_id"),
    env.DB.prepare("SELECT id, title, type, book_id, chapter_id, level_id, time_zone, duration_sec, question_count, pass_pct, xp_reward, opens_at, closes_at FROM exams WHERE status = 'published'"),
    env.DB.prepare('SELECT * FROM announcements WHERE expires_at IS NULL OR expires_at > ? ORDER BY created_at DESC LIMIT 30').bind(now()),
    env.DB.prepare("SELECT key, value_json FROM config WHERE key != 'focus_sound'"),
  ]);
  const url = Object.fromEntries(versions.results.map((v) => [v.resource_id, v.url]));
  const vids = Object.fromEntries(videos.results.map((v) => [v.id, v]));
  const qCount = Object.fromEntries(questions.results.map((q) => [q.chapter_id, q.n]));
  const notesBy = Object.fromEntries(notes.results.map((n) => [n.chapter_id, JSON.parse(n.sections_json)]));
  const qaBy = {};
  for (const q of qaRows.results) (qaBy[q.chapter_id] ||= []).push({ id: q.id, question: q.question, answer: q.answer, sort: q.sort });
  const resBy = {};
  for (const r of resources.results) (resBy[r.chapter_id] ||= []).push({ id: r.id, type: r.type, title: r.title, pages: r.pages, url: r.video_asset_id ? vids[r.video_asset_id]?.url : url[r.id] || null, version: r.current_version });
  const chBy = {};
  for (const c of chapters.results) (chBy[c.book_id] ||= []).push({ id: c.id, parentChapterId: c.parent_chapter_id || null, number: c.number, title: c.title, resources: resBy[c.id] || [], hasNotes: !!notesBy[c.id], qaCount: (qaBy[c.id] || []).length, questionCount: qCount[c.id] || 0 });
  const docByBook = {};
  for (const b of books.results) {
    const orderedChs = [...(chBy[b.id] || [])].sort((a, x) => (a.number === 0 && x.number !== 0 ? -1 : x.number === 0 && a.number !== 0 ? 1 : a.number - x.number));
    for (const c of orderedChs) {
      const doc = (c.resources || []).find((r) => (r.type === 'pdf' || r.type === 'ppt') && r.url);
      if (doc) { docByBook[b.id] = { url: doc.url, type: doc.type }; break; }
    }
  }
  const lvBy = {};
  for (const bl of bookLevels.results) (lvBy[bl.book_id] ||= []).push(bl.level_id);
  const data = {
    levels: levels.results, subjects: subjects.results,
    books: books.results.map((b) => {
      const firstDoc = docByBook[b.id] || null;
      return {
        id: b.id, title: b.title, subjectId: b.subject_id, edition: b.edition, author: b.author,
        cover: [b.cover_c1, b.cover_c2],
        coverImage: b.cover_image || driveThumbFromUrl(firstDoc?.url) || null,
        coverRatio: b.cover_ratio ?? null,
        previewDoc: firstDoc,
        featuredRank: b.featured_rank, levels: lvBy[b.id] || [], chapters: chBy[b.id] || [],
      };
    }),
    notes: notesBy, qa: qaBy, exams: exams.results, announcements: ann.results,
    config: Object.fromEntries(cfg.results.map((r) => [r.key, JSON.parse(r.value_json)])),
  };
  const text = JSON.stringify(data);
  const hash = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text));
  const etag = `"${[...new Uint8Array(hash)].slice(0, 12).map((b) => b.toString(16).padStart(2, '0')).join('')}"`;
  if (env?.DB) catalogCache.set(env.DB, { text, etag, expiresAt: now() + CATALOG_TTL_MS });
  if (req.headers.get('if-none-match') === etag) return new Response(null, { status: 304, headers: { etag, 'cache-control': 'private, no-cache' } });
  return new Response(text, { headers: { 'content-type': 'application/json; charset=utf-8', etag, 'cache-control': 'private, no-cache' } });
}

async function updateMe(env, ctx, input) {
  const sets = [];
  const vals = [];
  if ('display_name' in input) { sets.push('display_name = ?'); vals.push(str(input.display_name, { min: 2, max: 60, field: 'Name' })); }
  if ('institution' in input) { sets.push('institution = ?'); vals.push(str(input.institution, { max: 100, field: 'Institution' })); }
  if ('grp' in input) { sets.push('grp = ?'); vals.push(str(input.grp, { min: 2, max: 40, field: 'Group' })); }
  if ('level_id' in input) { if (!LEVELS.has(input.level_id)) throw new HttpError(400, 'invalid-argument', 'Unknown learning language'); sets.push('level_id = ?'); vals.push(input.level_id); }
  if ('locale' in input) { if (!LOCALES.has(input.locale)) throw new HttpError(400, 'invalid-argument', 'Unknown language'); sets.push('locale = ?'); vals.push(input.locale); }
  if ('profile_visibility' in input) { if (!['public', 'followers', 'private'].includes(input.profile_visibility)) throw new HttpError(400, 'invalid-argument', 'Unknown visibility'); sets.push('profile_visibility = ?'); vals.push(input.profile_visibility); }
  if ('onboarding_completed' in input) {
    if (typeof input.onboarding_completed !== 'boolean') throw new HttpError(400, 'invalid-argument', 'onboarding_completed must be boolean');
    const settings = parseSettings(ctx.user.settings_json);
    settings.onboarding_completed = input.onboarding_completed;
    sets.push('settings_json = ?'); vals.push(JSON.stringify(settings));
  }
  if ('photo_url' in input) {
    const p = input.photo_url;
    if (p !== null && !(typeof p === 'string' && /^https:\/\//.test(p) && p.length < 500)) throw new HttpError(400, 'invalid-argument', 'Photo must be an https link');
    sets.push('photo_url = ?'); vals.push(p);
  }
  if (!sets.length) throw new HttpError(400, 'invalid-argument', 'Nothing to update');
  sets.push('updated_at = ?'); vals.push(now());
  await env.DB.prepare(`UPDATE users SET ${sets.join(', ')} WHERE uid = ?`).bind(...vals, ctx.user.uid).run();
  return shapeProfile(await env.DB.prepare('SELECT * FROM users WHERE uid = ?').bind(ctx.user.uid).first());
}

/** Deletes personal data and removes attempts; authored posts remain anonymous. */
async function deleteMe(env, ctx) {
  const uid = ctx.user.uid;
  await env.DB.batch([
    env.DB.prepare("UPDATE posts SET author_name = 'Former member', author_uid = 'deleted' WHERE author_uid = ?").bind(uid),
    env.DB.prepare("UPDATE comments SET author_name = 'Former member', author_uid = 'deleted' WHERE author_uid = ?").bind(uid),
    ...['study_events', 'daily_stats', 'daily_subject_stats', 'completions', 'xp_ledger', 'achievements', 'notifications', 'post_likes', 'poll_votes', 'group_members', 'attempts']
      .map((t) => env.DB.prepare(`DELETE FROM ${t} WHERE uid = ?`).bind(uid)),
    env.DB.prepare('DELETE FROM follows WHERE follower_uid = ? OR followee_uid = ?').bind(uid, uid),
    env.DB.prepare('DELETE FROM blocks WHERE uid = ? OR blocked_uid = ?').bind(uid, uid),
    env.DB.prepare('DELETE FROM users WHERE uid = ?').bind(uid),
  ]);
  await audit(env, ctx, 'account.delete', uid);
  return { deleted: true };
}

async function setRole(env, ctx, uid, role) {
  requireRole(ctx.user, 'super_admin');
  if (!(role in ROLE_RANK)) throw new HttpError(400, 'invalid-argument', 'Unknown role');
  if (uid === ctx.user.uid && role !== 'super_admin') throw new HttpError(400, 'failed-precondition', 'You cannot remove your own super admin role');
  const r = await env.DB.prepare('UPDATE users SET role = ?, updated_at = ? WHERE uid = ?').bind(role, now(), uid).run();
  if (!r.meta?.changes) throw new HttpError(404, 'not-found', 'User not found');
  await audit(env, ctx, 'user.setRole', uid, { role });
  return { uid, role };
}

async function putConfig(env, ctx, key, value) {
  requireRole(ctx.user, 'admin');
  if (!/^[a-z][a-zA-Z0-9_.-]{1,40}$/.test(key)) throw new HttpError(400, 'invalid-argument', 'Invalid config key');
  const text = JSON.stringify(value);
  const maxLen = key === 'focus_sound' ? 2_000_000 : 50_000;
  if (text.length > maxLen) throw new HttpError(413, 'payload-too-large', 'Config value too large');
  await env.DB.prepare(`INSERT INTO config (key, value_json, updated_by, updated_at) VALUES (?, ?, ?, ?)
    ON CONFLICT(key) DO UPDATE SET value_json = excluded.value_json, updated_by = excluded.updated_by, updated_at = excluded.updated_at`)
    .bind(key, text, ctx.user.uid, now()).run();
  await audit(env, ctx, 'config.put', key);
  return { key, value };
}

async function listUsers(env, ctx, url) {
  requireRole(ctx.user, 'admin');
  const q = (url.searchParams.get('q') || '').trim().toLowerCase().slice(0, 80);
  const limit = Math.min(200, Number(url.searchParams.get('limit')) || 50);
  const before = Number(url.searchParams.get('before')) || 9e15;
  const rows = q
    ? await env.DB.prepare("SELECT * FROM users WHERE uid != 'deleted' AND (lower(display_name) LIKE ? OR lower(email) LIKE ?) AND created_at < ? ORDER BY created_at DESC LIMIT ?").bind(`%${q}%`, `%${q}%`, before, limit).all()
    : await env.DB.prepare("SELECT * FROM users WHERE uid != 'deleted' AND created_at < ? ORDER BY created_at DESC LIMIT ?").bind(before, limit).all();
  return { users: rows.results.map((u) => pick(u, [...PROFILE_FIELDS, 'last_seen_at', 'email_verified'])) };
}

async function setBlocked(env, ctx, uid, blocked) {
  requireRole(ctx.user, 'admin');
  const target = await env.DB.prepare('SELECT role FROM users WHERE uid = ?').bind(uid).first();
  if (!target) throw new HttpError(404, 'not-found', 'User not found');
  if (ROLE_RANK[target.role] >= ROLE_RANK[ctx.user.role]) throw new HttpError(403, 'permission-denied', 'You cannot block an admin of equal or higher rank');
  await env.DB.prepare('UPDATE users SET blocked = ?, updated_at = ? WHERE uid = ?').bind(blocked ? 1 : 0, now(), uid).run();
  await audit(env, ctx, blocked ? 'user.block' : 'user.unblock', uid);
  return { uid, blocked: !!blocked };
}

async function auditList(env, ctx, url) {
  requireRole(ctx.user, 'admin');
  const before = Number(url.searchParams.get('before')) || 9e15;
  const r = await env.DB.prepare('SELECT * FROM audit_logs WHERE created_at < ? ORDER BY created_at DESC LIMIT 100').bind(before).all();
  return { entries: r.results };
}


/* ============================== router ============================== */
function isOriginAllowed(origin, allowed) {
  if (!origin) return false;
  if (allowed.includes(origin)) return true;
  let parsed;
  try { parsed = new URL(origin); } catch { return false; }
  for (const rule of allowed) {
    const m = rule.match(/^(https?:)\/\/\*\.(.+)$/);
    if (m && parsed.protocol === m[1] && parsed.hostname.endsWith(`.${m[2]}`) && parsed.hostname.length > m[2].length + 1) {
      return true;
    }
  }
  return false;
}

function cors(env, req) {
  const origin = req.headers.get('origin');
  const allowed = String(env.ALLOWED_ORIGINS || '').split(',').map((s) => s.trim()).filter(Boolean);
  if (!isOriginAllowed(origin, allowed)) return {};
  return { 'access-control-allow-origin': origin, 'access-control-allow-methods': 'GET,POST,PATCH,PUT,DELETE,OPTIONS', 'access-control-allow-headers': 'authorization,content-type,if-none-match', 'access-control-expose-headers': 'etag', 'access-control-max-age': '600', vary: 'origin' };
}

const RELEASE_MIME = {
  pptx: 'application/vnd.openxmlformats-officedocument.presentationml.presentation',
  ppt: 'application/vnd.ms-powerpoint',
  docx: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  doc: 'application/msword',
  xlsx: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  xls: 'application/vnd.ms-excel',
  csv: 'text/csv; charset=utf-8',
  txt: 'text/plain; charset=utf-8',
  md: 'text/markdown; charset=utf-8',
  pdf: 'application/pdf',
  mp3: 'audio/mpeg',
  m4a: 'audio/mp4',
  wav: 'audio/wav',
  mp4: 'video/mp4',
  jpg: 'image/jpeg',
  jpeg: 'image/jpeg',
  png: 'image/png',
  webp: 'image/webp',
};

async function serveReleaseMedia(req, env, tag, file, fetcher = fetch) {
  if (!/^[A-Za-z0-9._-]{1,80}$/.test(tag) || !/^[A-Za-z0-9._-]{1,160}$/.test(file)) {
    throw new HttpError(400, 'invalid-argument', 'Invalid release media path');
  }
  const repo = String(env.RELEASE_REPO || '').replace(/^\/+|\/+$/g, '');
  if (!repo) {
    throw new HttpError(503, 'misconfigured', 'Release media repository is not configured');
  }
  const upstreamUrl = `https://github.com/${repo}/releases/download/${encodeURIComponent(tag)}/${encodeURIComponent(file)}`;
  const range = req.headers.get('range');
  const cache = typeof caches !== 'undefined' && caches?.default ? caches.default : null;
  const cacheKey = cache && req.method === 'GET' && !range ? new Request(upstreamUrl, { method: 'GET' }) : null;
  if (cacheKey) {
    const hit = await cache.match(cacheKey);
    if (hit) {
      const cloned = new Response(hit.body, hit);
      cloned.headers.set('access-control-allow-origin', '*');
      return cloned;
    }
  }
  const upstreamHeaders = { 'User-Agent': 'Sanzar-Media-Proxy/1.0' };
  if (range) upstreamHeaders.Range = range;
  const up = await fetcher(upstreamUrl, { method: req.method === 'HEAD' ? 'HEAD' : 'GET', headers: upstreamHeaders, redirect: 'follow' });
  if (!up.ok && up.status !== 206) {
    throw new HttpError(up.status === 404 ? 404 : 502, up.status === 404 ? 'not-found' : 'upstream-error', 'Media asset unavailable');
  }
  const ext = file.split('.').pop()?.toLowerCase() || '';
  const upType = up.headers.get('content-type') || '';
  const contentType = (!upType || upType.includes('octet-stream')) && RELEASE_MIME[ext] ? RELEASE_MIME[ext] : (upType || 'application/octet-stream');
  const outHeaders = new Headers({
    'content-type': contentType,
    'content-disposition': `inline; filename="${file}"`,
    'cache-control': 'public, max-age=86400, s-maxage=604800, immutable',
    'access-control-allow-origin': '*',
    'access-control-expose-headers': 'content-length, content-range, accept-ranges',
  });
  for (const h of ['content-length', 'content-range', 'accept-ranges', 'etag']) {
    const v = up.headers.get(h);
    if (v) outHeaders.set(h, v);
  }
  const resp = new Response(req.method === 'HEAD' ? null : up.body, { status: up.status, headers: outHeaders });
  if (cacheKey && up.status === 200) {
    try { await cache.put(cacheKey, resp.clone()); } catch { /* ignore cache put failure for very large streams */ }
  }
  return resp;
}

export async function handle(req, env, opts = {}) {
  const url = new URL(req.url);
  const rawPath = url.pathname.replace(/\/+$/, '') || '/';
  const path = rawPath === '/api/v1' ? '/v1' : rawPath.startsWith('/api/v1/') ? rawPath.slice(4) : rawPath;
  const normUrl = new URL(url.toString());
  normUrl.pathname = path;
  const m = req.method;
  const ctx = { ip: req.headers.get('cf-connecting-ip') || null, user: null };

  if (path === '/v1/health' || path === '/health') {
    let schema = 'missing';
    try { const r = await env.DB.prepare('SELECT COUNT(*) AS n FROM schema_migrations').first(); schema = `${r.n}/${MIGRATIONS.length}`; } catch { /* not migrated */ }
    return json({ ok: true, env: env.APP_ENV || 'unknown', schema, time: new Date().toISOString() });
  }

  if (path === '/v1/resources/manifest' && m === 'GET') {
    const [manifests, resRows] = await env.DB.batch([
      env.DB.prepare('SELECT id, version, url, size_bytes, sha256, required, platform_min_version, metadata_json, updated_at FROM resource_manifest ORDER BY id'),
      env.DB.prepare(`SELECT r.id, r.chapter_id, r.type, r.title, rv.version, rv.url, rv.checksum, rv.size_bytes
        FROM resources r JOIN resource_versions rv ON rv.resource_id = r.id AND rv.version = r.current_version
        WHERE r.status = 'published' AND rv.url IS NOT NULL ORDER BY r.chapter_id, r.sort`),
    ]);
    const items = [
      ...manifests.results.map((r) => ({
        id: r.id, version: r.version, url: r.url, sizeBytes: r.size_bytes, sha256: r.sha256,
        required: !!r.required, platformMinVersion: r.platform_min_version,
        metadata: JSON.parse(r.metadata_json || '{}'), updatedAt: r.updated_at,
      })),
      ...resRows.results.filter((r) => r.checksum).map((r) => ({
        id: r.id, version: String(r.version), url: r.url, sizeBytes: r.size_bytes || 0, sha256: r.checksum,
        required: false, type: r.type, title: r.title, chapterId: r.chapter_id,
      })),
    ];
    return json({ resources: items, serverTime: now() });
  }

  if (m === 'GET' && path === '/v1/dictionary') {
    return json(await searchDictionary(env, normUrl));
  }
  if (m === 'GET' && path === '/v1/dictionary/entry') {
    return json(await getDictionaryEntryDetails(env, normUrl));
  }
  if (m === 'GET' && path === '/v1/dictionary/tts') {
    return handleDictionaryTts(normUrl);
  }
  if (m === 'POST' && (path === '/v1/translation' || path === '/v1/translation/detect' || path === '/v1/dictionary/insights')) {
    await rateLimit(env, `ip:${ctx.ip || 'anon'}:dict`, RATE.write);
    const pubDict = await routeDictionaryPublic(req, env, normUrl);
    if (pubDict) return pubDict;
  }

  if ((m === 'GET' || m === 'HEAD') && path.startsWith('/v1/media/release/')) {
    const parts = path.slice('/v1/media/release/'.length).split('/').filter(Boolean);
    if (parts.length !== 2) throw new HttpError(404, 'not-found', 'Release media not found');
    let tag, file;
    try { tag = decodeURIComponent(parts[0]); file = decodeURIComponent(parts[1]); }
    catch { throw new HttpError(404, 'not-found', 'Release media not found'); }
    return serveReleaseMedia(req, env, tag, file, opts.fetcher || fetch);
  }

  if (m === 'GET' && path.startsWith('/v1/media/')) {
    let key;
    try { key = decodeURIComponent(path.slice('/v1/media/'.length)); }
    catch { throw new HttpError(404, 'not-found', 'Media not found'); }
    return serveCommunityMedia(env, key);
  }

  // Everything else requires a signed-in user.
  const auth = req.headers.get('authorization') || '';
  if (!auth.startsWith('Bearer ')) throw new HttpError(401, 'unauthenticated', 'Sign in required');
  const token = auth.slice(7).trim();
  const authMode = env.LOGTO_AUTH_MODE || (env.LOGTO_API_RESOURCE ? 'jwt' : 'userinfo');
  const claims = authMode === 'userinfo'
    ? await verifyLogtoUserInfoToken(token, { issuer: env.LOGTO_ISSUER || DEFAULT_LOGTO_ISSUER }, opts)
    : await verifyLogtoToken(token, {
      issuer: env.LOGTO_ISSUER || DEFAULT_LOGTO_ISSUER,
      jwksUrl: env.LOGTO_JWKS_URL || DEFAULT_LOGTO_JWKS_URL,
      audience: env.LOGTO_API_RESOURCE || DEFAULT_LOGTO_AUDIENCES,
    }, opts);

  // Bootstrap: before migrations exist, only owners may run /v1/admin/migrate.
  if (path === '/v1/admin/migrate' && m === 'POST') {
    const owners = String(env.SUPER_ADMIN_EMAILS || '').toLowerCase().split(',').map((s) => s.trim());
    if (!claims.emailVerified || !owners.includes(String(claims.email).toLowerCase())) throw new HttpError(403, 'permission-denied', 'Only the owner can run migrations');
    const res = await migrate(env);
    ctx.user = await loadUser(env, claims);
    await audit(env, ctx, 'schema.migrate', res.applied.join(',') || 'none');
    return json(res);
  }

  ctx.user = await loadUser(env, claims, opts.execCtx || null);
  const isWrite = m !== 'GET';
  const isAdminPath = path.startsWith('/v1/admin/');
  const rateKey = `u:${ctx.user.uid}:${isAdminPath ? 'a' : isWrite ? 'w' : 'r'}`;
  const rateSpec = isAdminPath ? RATE.admin : isWrite ? RATE.write : RATE.default;
  if (isWrite) {
    await rateLimit(env, rateKey, rateSpec);
  } else {
    memoryRateLimit(rateKey, rateSpec);
  }
  if (ctx.user.blocked && isWrite) throw new HttpError(403, 'permission-denied', 'Your account has been restricted by the admin');

  let mm;
  if ((path === '/v1/me' || path === '/v1/profile') && m === 'GET') return json({ user: shapeProfile(ctx.user) });
  if ((path === '/v1/me' || path === '/v1/profile') && m === 'PATCH') return json({ user: await updateMe(env, ctx, await body(req, 10_000)) });
  if (path === '/v1/me' && m === 'DELETE') return json(await deleteMe(env, ctx));
  if (path === '/v1/catalog' && m === 'GET') return catalog(env, req);
  if (path === '/v1/config' && m === 'GET') return json({ config: await getConfig(env) });

  // ----- admin -----
  if (path === '/v1/admin/users' && m === 'GET') return json(await listUsers(env, ctx, normUrl));
  if ((mm = path.match(/^\/v1\/admin\/users\/([\w-]{1,128})\/role$/)) && m === 'PUT') return json(await setRole(env, ctx, mm[1], (await body(req, 1000)).role));
  if ((mm = path.match(/^\/v1\/admin\/users\/([\w-]{1,128})\/block$/)) && m === 'PUT') return json(await setBlocked(env, ctx, mm[1], (await body(req, 1000)).blocked));
  if ((mm = path.match(/^\/v1\/admin\/config\/([\w.-]{1,40})$/)) && m === 'PUT') {
    const res = await putConfig(env, ctx, mm[1], (await body(req, mm[1] === 'focus_sound' ? 2_100_000 : 60_000)).value);
    invalidateCatalogCache(env);
    return json(res);
  }
  if (path === '/v1/admin/audit' && m === 'GET') return json(await auditList(env, ctx, normUrl));
  const featured = (await routeDictionaryAuth(req, env, ctx, normUrl)) || (await routeFeatures(req, env, ctx, normUrl)) || (await routeAdmin(req, env, ctx, normUrl));
  if (featured) {
    if (isAdminPath && isWrite) invalidateCatalogCache(env);
    return featured;
  }

  throw new HttpError(404, 'not-found', 'No such endpoint');
}

export default {
  async fetch(req, env, execCtx, opts) {
    const headers = cors(env, req);
    if (req.method === 'OPTIONS') return new Response(null, { status: 204, headers });
    try {
      const res = await handle(req, env, { ...(opts || {}), execCtx });
      for (const [k, v] of Object.entries(headers)) res.headers.set(k, v);
      return res;
    } catch (e) {
      if (e instanceof HttpError) {
        const extra = e.retryAfter ? { 'retry-after': String(e.retryAfter) } : {};
        return json({ error: { code: e.code, message: e.message } }, e.status, { ...headers, ...extra });
      }
      console.error('Unhandled', e?.stack || e);
      return json({ error: { code: 'internal', message: 'Something went wrong on the server' } }, 500, headers);
    }
  },
};
