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

  return data as T;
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
  return data as T;
}

const K_CAT = 'sanzar.catalog.body';
const K_ETAG = 'sanzar.catalog.etag';

export function readCachedCatalog(): { catalog: Catalog; offline: boolean } | null {
  try {
    const cachedRaw = localStorage.getItem(K_CAT);
    if (!cachedRaw) return null;
    const catalog = JSON.parse(cachedRaw) as Catalog;
    const offline = typeof navigator !== 'undefined' && navigator.onLine === false;
    return { catalog, offline };
  } catch {
    return null;
  }
}

export async function fetchCatalogWithCache(): Promise<{ catalog: Catalog; offline: boolean }> {
  const cachedEntry = readCachedCatalog();
  const cached = cachedEntry?.catalog ?? null;
  const etag = cached ? localStorage.getItem(K_ETAG) : null;
  const isActuallyOffline = () => typeof navigator !== 'undefined' && navigator.onLine === false;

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
    if (etag) headers['If-None-Match'] = etag;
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
    const text = await res.text();
    const parsed = JSON.parse(text) as Catalog;
    localStorage.setItem(K_CAT, text);
    const nextEtag = res.headers.get('etag');
    if (nextEtag) localStorage.setItem(K_ETAG, nextEtag);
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
