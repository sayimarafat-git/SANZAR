import type { Catalog } from './models';

type TokenProvider = (forceRefresh?: boolean) => Promise<string | null>;
let tokenProvider: TokenProvider | null = null;

export function setAuthTokenProvider(provider: TokenProvider | null) {
  tokenProvider = provider;
}

export function hasAuthTokenProvider(): boolean {
  return tokenProvider !== null;
}

export async function getAuthToken(forceRefresh = false): Promise<string | null> {
  if (!tokenProvider) return null;
  return tokenProvider(forceRefresh);
}

const isLocalHost =
  typeof window !== 'undefined' && ['localhost', '127.0.0.1'].includes(window.location.hostname);

const configuredApiBase = (import.meta.env.VITE_API_BASE || '').trim();
const defaultApiBase = isLocalHost ? 'http://localhost:8787' : 'https://api.sanzar.pro';

export const API_BASE = (configuredApiBase || defaultApiBase).replace(/\/+$/, '');
const parsedApiBase = new URL(API_BASE);
if (typeof window !== 'undefined' && window.location.protocol === 'https:' && parsedApiBase.protocol !== 'https:') {
  throw new Error('VITE_API_BASE must use HTTPS on secure websites');
}

const DEFAULT_TIMEOUT_MS = 8000;

async function fetchWithTimeout(input: string, init: RequestInit = {}, timeoutMs = DEFAULT_TIMEOUT_MS): Promise<Response> {
  const controller = new AbortController();
  const timer = window.setTimeout(() => controller.abort(), timeoutMs);
  try {
    return await fetch(input, { ...init, signal: init.signal ?? controller.signal });
  } finally {
    window.clearTimeout(timer);
  }
}

export class ApiError extends Error {
  constructor(
    public status: number,
    public code: string,
    message: string,
    public isNetwork = false
  ) {
    super(message);
  }
}

export function errorText(e: unknown): string {
  if (e instanceof ApiError) return e.message;
  if (e instanceof Error) return e.message;
  return 'Something went wrong';
}

export async function apiRequest<T = any>(
  endpoint: string,
  options: RequestInit & { bodyJson?: unknown } = {}
): Promise<T> {
  let body = options.body;
  const baseHeaders = new Headers(options.headers || {});
  if (options.bodyJson !== undefined) {
    body = JSON.stringify(options.bodyJson);
    if (!baseHeaders.has('Content-Type')) {
      baseHeaders.set('Content-Type', 'application/json');
    }
  } else if (!baseHeaders.has('Content-Type') && !(body instanceof FormData) && body !== undefined) {
    baseHeaders.set('Content-Type', 'application/json');
  }

  const execute = async (forceRefresh: boolean): Promise<Response> => {
    const headers = new Headers(baseHeaders);
    let token: string | null = null;
    try {
      token = await getAuthToken(forceRefresh);
    } catch (e) {
      if (forceRefresh) {
        throw new ApiError(
          0,
          'token-unavailable',
          e instanceof Error ? `Could not obtain API access token: ${e.message}` : 'Could not obtain API access token'
        );
      }
    }
    if (token) {
      headers.set('Authorization', `Bearer ${token}`);
    }
    try {
      return await fetchWithTimeout(`${API_BASE}${endpoint}`, {
        ...options,
        body,
        headers,
      });
    } catch {
      throw new ApiError(0, 'network', 'Network error — check your connection and try again.', true);
    }
  };

  let response = await execute(false);
  if (response.status === 401 && hasAuthTokenProvider()) {
    const refreshed = await execute(true);
    response = refreshed;
  }

  const data = await response.json().catch(() => ({}));
  if (!response.ok) {
    const msg =
      data?.error?.message ||
      (typeof data?.error === 'string' ? data.error : null) ||
      data?.message ||
      `Request failed (${response.status})`;
    const code = data?.error?.code || `http-${response.status}`;
    throw new ApiError(response.status, code, msg);
  }

  notifySaved(options.method, endpoint);
  return data as T;
}

// ---------------------------------------------------------------------------
// Global "saved" feedback: successful write requests emit an event that the
// ToastProvider turns into a short confirmation (unless the page already
// showed its own toast). Background/non-save writes are excluded.
// ---------------------------------------------------------------------------
export const SAVED_EVENT = 'sanzar:saved';
const SILENT_WRITE_PATTERNS = [
  /^\/v1\/notifications\/read/,
  /^\/v1\/study\/events/,
  /^\/v1\/translation(\/history|\?|$)/,
  /^\/v1\/tutor\//,
  /^\/v1\/dictionary\/insights/,
  /^\/v1\/sync/,
];

function notifySaved(method: string | undefined, endpoint: string) {
  const m = (method || 'GET').toUpperCase();
  if (m === 'GET' || m === 'HEAD') return;
  if (SILENT_WRITE_PATTERNS.some((re) => re.test(endpoint))) return;
  if (typeof window === 'undefined') return;
  window.dispatchEvent(new CustomEvent(SAVED_EVENT, { detail: { method: m, endpoint } }));
}

export async function apiUploadBytes<T = any>(
  endpoint: string,
  bytes: ArrayBuffer | Uint8Array,
  mime: string
): Promise<T> {
  const execute = async (forceRefresh: boolean): Promise<Response> => {
    const headers = new Headers({ 'Content-Type': mime });
    let token: string | null = null;
    try {
      token = await getAuthToken(forceRefresh);
    } catch (e) {
      if (forceRefresh) {
        throw new ApiError(
          0,
          'token-unavailable',
          e instanceof Error ? `Could not obtain API access token: ${e.message}` : 'Could not obtain API access token'
        );
      }
    }
    if (token) {
      headers.set('Authorization', `Bearer ${token}`);
    }
    try {
      return await fetch(`${API_BASE}${endpoint}`, {
        method: 'POST',
        headers,
        body: bytes as BodyInit,
      });
    } catch {
      throw new ApiError(0, 'network', 'Network error — upload failed.', true);
    }
  };

  let response = await execute(false);
  if (response.status === 401 && hasAuthTokenProvider()) {
    response = await execute(true);
  }
  const data = await response.json().catch(() => ({}));
  if (!response.ok) {
    throw new ApiError(
      response.status,
      data?.error?.code || `http-${response.status}`,
      data?.error?.message || `Upload failed (${response.status})`
    );
  }
  notifySaved('POST', endpoint);
  return data as T;
}

// ---------------------------------------------------------------------------
// Catalog cache
// - In-memory copy: decoded once per session, reused by every page.
// - IndexedDB copy: async, non-blocking persistence for offline / fast startup.
// (Previously localStorage + JSON.parse, which blocked the main thread.)
// ---------------------------------------------------------------------------

/** How long React Query treats the catalog as fresh (fewer server requests). */
export const CATALOG_STALE_MS = 10 * 60 * 1000;

const LEGACY_K_CAT = 'sanzar.catalog.body';
const LEGACY_K_ETAG = 'sanzar.catalog.etag';
const IDB_NAME = 'sanzar-cache';
const IDB_STORE = 'kv';
const IDB_KEY = 'catalog';

interface StoredCatalog {
  catalog: Catalog;
  etag: string | null;
}

let memCatalog: StoredCatalog | null = null;
let loadPromise: Promise<StoredCatalog | null> | null = null;
let dbPromise: Promise<IDBDatabase | null> | null = null;

function openCacheDb(): Promise<IDBDatabase | null> {
  if (dbPromise) return dbPromise;
  dbPromise = new Promise((resolve) => {
    try {
      if (typeof indexedDB === 'undefined') return resolve(null);
      const req = indexedDB.open(IDB_NAME, 1);
      req.onupgradeneeded = () => {
        if (!req.result.objectStoreNames.contains(IDB_STORE)) req.result.createObjectStore(IDB_STORE);
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => resolve(null);
      req.onblocked = () => resolve(null);
    } catch {
      resolve(null);
    }
  });
  return dbPromise;
}

async function idbGet<T>(key: string): Promise<T | null> {
  const db = await openCacheDb();
  if (!db) return null;
  return new Promise((resolve) => {
    try {
      const req = db.transaction(IDB_STORE, 'readonly').objectStore(IDB_STORE).get(key);
      req.onsuccess = () => resolve((req.result as T) ?? null);
      req.onerror = () => resolve(null);
    } catch {
      resolve(null);
    }
  });
}

async function idbSet(key: string, value: unknown): Promise<void> {
  const db = await openCacheDb();
  if (!db) return;
  await new Promise<void>((resolve) => {
    try {
      const tx = db.transaction(IDB_STORE, 'readwrite');
      tx.objectStore(IDB_STORE).put(value, key);
      tx.oncomplete = () => resolve();
      tx.onerror = () => resolve();
      tx.onabort = () => resolve();
    } catch {
      resolve();
    }
  });
}

async function idbDelete(key: string): Promise<void> {
  const db = await openCacheDb();
  if (!db) return;
  await new Promise<void>((resolve) => {
    try {
      const tx = db.transaction(IDB_STORE, 'readwrite');
      tx.objectStore(IDB_STORE).delete(key);
      tx.oncomplete = () => resolve();
      tx.onerror = () => resolve();
    } catch {
      resolve();
    }
  });
}

/** One-time migration of the old localStorage cache, then frees localStorage. */
function takeLegacyCatalog(): StoredCatalog | null {
  try {
    const raw = localStorage.getItem(LEGACY_K_CAT);
    const etag = localStorage.getItem(LEGACY_K_ETAG);
    localStorage.removeItem(LEGACY_K_CAT);
    localStorage.removeItem(LEGACY_K_ETAG);
    if (!raw) return null;
    return { catalog: JSON.parse(raw) as Catalog, etag };
  } catch {
    return null;
  }
}

function loadStoredCatalog(): Promise<StoredCatalog | null> {
  if (memCatalog) return Promise.resolve(memCatalog);
  if (loadPromise) return loadPromise;
  loadPromise = (async () => {
    let stored = await idbGet<StoredCatalog>(IDB_KEY);
    if (!stored) {
      stored = takeLegacyCatalog();
      if (stored) void idbSet(IDB_KEY, stored);
    }
    if (stored && !memCatalog) memCatalog = stored;
    return memCatalog;
  })().finally(() => {
    loadPromise = null;
  });
  return loadPromise;
}

function saveCatalog(catalog: Catalog, etag: string | null) {
  memCatalog = { catalog, etag };
  void idbSet(IDB_KEY, memCatalog);
}

/** Clears cached catalog (memory + IndexedDB), e.g. on sign-out. */
export async function clearCachedCatalog(): Promise<void> {
  memCatalog = null;
  await idbDelete(IDB_KEY);
}

const isActuallyOffline = () => typeof navigator !== 'undefined' && navigator.onLine === false;

export async function readCachedCatalog(): Promise<{ catalog: Catalog; offline: boolean } | null> {
  const stored = await loadStoredCatalog();
  return stored ? { catalog: stored.catalog, offline: isActuallyOffline() } : null;
}

export async function fetchCatalogWithCache(): Promise<{ catalog: Catalog; offline: boolean }> {
  const stored = await loadStoredCatalog();
  const cached = stored?.catalog ?? null;
  const etag = stored?.etag ?? null;

  let token = await getAuthToken();
  for (let i = 0; !token && i < 4; i++) {
    await new Promise((r) => setTimeout(r, 50));
    token = await getAuthToken();
  }
  if (!token) {
    if (cached) return { catalog: cached, offline: isActuallyOffline() };
    throw new ApiError(401, 'unauthenticated', 'Sign in required');
  }

  const attemptFetch = async (forceRefresh = false): Promise<{ catalog: Catalog; offline: boolean }> => {
    let requestToken: string | null;
    try {
      requestToken = forceRefresh ? await getAuthToken(true) : token;
    } catch (e) {
      throw new ApiError(
        0,
        'token-unavailable',
        e instanceof Error ? `Could not obtain API access token: ${e.message}` : 'Could not obtain API access token'
      );
    }
    if (!requestToken) throw new ApiError(401, 'unauthenticated', 'Sign in required');
    const headers: Record<string, string> = { Authorization: `Bearer ${requestToken}` };
    if (etag && cached) headers['If-None-Match'] = etag;
    const res = await fetchWithTimeout(`${API_BASE}/v1/catalog`, { headers });
    if (res.status === 401 && !forceRefresh && hasAuthTokenProvider()) {
      return attemptFetch(true);
    }
    if (res.status === 304 && cached) {
      return { catalog: cached, offline: false };
    }
    if (!res.ok) {
      const err = await res.json().catch(() => ({}));
      throw new ApiError(res.status, err?.error?.code || 'http', err?.error?.message || 'Catalog failed');
    }
    const parsed = (await res.json()) as Catalog;
    saveCatalog(parsed, res.headers.get('etag'));
    return { catalog: parsed, offline: false };
  };

  try {
    return await attemptFetch();
  } catch (e) {
    // Retry once on transient network/deploy blips when browser is online
    if (!isActuallyOffline() && !(e instanceof ApiError && e.status >= 400 && e.status < 500)) {
      await new Promise((r) => setTimeout(r, 500));
      try {
        return await attemptFetch();
      } catch {
        // Fall through to cache fallback below
      }
    }
    if (cached && (!(e instanceof ApiError) || e.isNetwork || e.status >= 500)) {
      return { catalog: cached, offline: isActuallyOffline() };
    }
    if (e instanceof ApiError) throw e;
    throw new ApiError(0, 'network', 'Offline and no cached catalog', true);
  }
}
