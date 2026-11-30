import { UserScope, type LogtoConfig } from '@logto/react';

export const LOGTO_ENDPOINT =
  (import.meta.env.VITE_LOGTO_ENDPOINT || '').trim();

export const LOGTO_APP_ID =
  (import.meta.env.VITE_LOGTO_APP_ID || '').trim();

export const LOGTO_API_RESOURCE =
  (import.meta.env.VITE_LOGTO_API_RESOURCE || 'https://api.sanzar.pro').trim();

export const logtoConfig: LogtoConfig = {
  endpoint: LOGTO_ENDPOINT,
  appId: LOGTO_APP_ID,
  scopes: [UserScope.Email, UserScope.Profile],
  resources: [LOGTO_API_RESOURCE],
};

export function getCallbackUrl(): string {
  return `${window.location.origin}/callback`;
}

export function getPostSignOutUrl(): string {
  return window.location.origin;
}
