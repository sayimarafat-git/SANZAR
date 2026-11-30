import React, { createContext, useContext, useEffect, useRef, useState } from 'react';
import { useLogto } from '@logto/react';
import { useQueryClient } from '@tanstack/react-query';

import { apiRequest, errorText, readCachedCatalog, setAuthTokenProvider, ApiError } from './api-client';
import { getCallbackUrl, getPostSignOutUrl } from './logto';
import { atLeast, type Role, type UserProfile } from './models';
import {
  clearGuestProfileDirty,
  loadGuestProfile,
  resetGuestProfileStorage,
  saveGuestProfile,
  type GuestProfile,
} from './guest-profile';
import {
  migrateGuestDictionaryToUser,
  syncSavedVocabulary,
  syncTranslationHistory,
} from '../features/dictionary/dictionary-db';

export interface AuthUser {
  uid: string;
  email: string | null;
  displayName: string | null;
  emailVerified: boolean;
  photoURL: string | null;
}

interface AuthContextType {
  user: AuthUser | null;
  profile: UserProfile | null;
  guestProfile: GuestProfile;
  profileLoaded: boolean;
  loading: boolean;
  authError: string | null;
  serverError: string | null;
  isAdmin: boolean;
  isStaff: boolean;
  guestMode: boolean;
  setGuestMode: (v: boolean) => void;
  updateGuestProfile: (patch: Partial<GuestProfile>) => GuestProfile;
  resetGuestProfile: () => GuestProfile;
  atLeastRole: (min: Role) => boolean;
  signIn: () => Promise<void>;
  signOut: () => Promise<void>;
  refreshProfile: () => Promise<void>;
  updateProfile: (patch: Record<string, unknown>) => Promise<void>;
  deleteAccount: () => Promise<void>;
}

const AuthContext = createContext<AuthContextType>({
  user: null,
  profile: null,
  guestProfile: loadGuestProfile(),
  profileLoaded: false,
  loading: true,
  authError: null,
  serverError: null,
  isAdmin: false,
  isStaff: false,
  guestMode: false,
  setGuestMode: () => {},
  updateGuestProfile: () => loadGuestProfile(),
  resetGuestProfile: () => loadGuestProfile(),
  atLeastRole: () => false,
  signIn: async () => {},
  signOut: async () => {},
  refreshProfile: async () => {},
  updateProfile: async () => {},
  deleteAccount: async () => {},
});

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const queryClient = useQueryClient();
  const {
    isAuthenticated,
    isLoading: logtoLoading,
    error: logtoError,
    getAccessToken,
    clearAccessToken,
    getIdTokenClaims,
    signIn: logtoSignIn,
    signOut: logtoSignOut,
  } = useLogto();

  const refreshInFlightRef = useRef<Promise<string | null> | null>(null);

  const [user, setUser] = useState<AuthUser | null>(null);
  const [profile, setProfile] = useState<UserProfile | null>(null);
  const [guestProfile, setGuestProfile] = useState<GuestProfile>(() => loadGuestProfile());
  const [profileLoaded, setProfileLoaded] = useState(false);
  const [loading, setLoading] = useState(true);
  const [serverError, setServerError] = useState<string | null>(null);
  const [guestMode, setGuestModeState] = useState(() => localStorage.getItem('sanzar.guest') === '1');

  const setGuestMode = (v: boolean) => {
    setGuestModeState(v);
    if (v) localStorage.setItem('sanzar.guest', '1');
    else localStorage.removeItem('sanzar.guest');
  };

  const updateGuestProfile = (patch: Partial<GuestProfile>): GuestProfile => {
    const next = saveGuestProfile(patch, true);
    setGuestProfile(next);
    return next;
  };

  const resetGuestProfile = (): GuestProfile => {
    const fresh = resetGuestProfileStorage();
    setGuestProfile(fresh);
    return fresh;
  };

  const fallbackProfile = (currentUser: AuthUser): UserProfile => ({
    uid: currentUser.uid,
    email: currentUser.email,
    display_name: currentUser.displayName || currentUser.email?.split('@')[0] || 'Student',
    role: 'student',
    email_verified: currentUser.emailVerified,
    level_id: null,
    profile_visibility: 'private',
    onboarding_completed: true,
  });

  const syncGuestCacheToAccount = async (currentUser: AuthUser, serverProfile: UserProfile | null) => {
    // Migrate guest records, then always flush pending account records and fetch server changes.
    try {
      await migrateGuestDictionaryToUser(currentUser.uid);
      await Promise.all([
        syncSavedVocabulary(currentUser.uid),
        syncTranslationHistory(currentUser.uid),
      ]);
    } catch (e) {
      setServerError(errorText(e));
    }

    // Sync customized guest profile fields to the account if not already set.
    try {
      const cached = loadGuestProfile();
      if (!cached.dirty) return;
      const patch: Record<string, unknown> = {};
      const defaultName = !serverProfile?.display_name || serverProfile.display_name === 'Student';
      if (cached.display_name && cached.display_name !== 'Guest Learner' && defaultName) {
        patch.display_name = cached.display_name;
      }
      if (cached.level_id && !serverProfile?.level_id) {
        patch.level_id = cached.level_id;
      }
      if (cached.institution && !serverProfile?.institution) {
        patch.institution = cached.institution;
      }
      if (cached.locale && !serverProfile?.locale) {
        patch.locale = cached.locale;
      }
      if (Object.keys(patch).length > 0) {
        const res = await apiRequest<{ user: UserProfile }>('/v1/me', {
          method: 'PATCH',
          bodyJson: patch,
        });
        setProfile(res.user);
      }
      clearGuestProfileDirty();
      setGuestProfile(loadGuestProfile());
    } catch (e) {
      setServerError(errorText(e));
    }
  };

  const ensureProfile = async (currentUser: AuthUser): Promise<UserProfile> => {
    // Try to fetch an existing profile first
    try {
      const data = await apiRequest<{ user: UserProfile }>('/v1/me');
      return data.user; // ✅ Profile exists
    } catch (e) {
      // If the backend says the profile is missing, create it
      if (e instanceof ApiError && e.status === 404) {
        const newProfile: Partial<UserProfile> = {
          uid: currentUser.uid,
          email: currentUser.email,
          display_name:
            currentUser.displayName ||
            currentUser.email?.split('@')[0] ||
            'Student',
          role: 'student',
          email_verified: currentUser.emailVerified,
        };
        const created = await apiRequest<{ user: UserProfile }>('/v1/me', {
          method: 'POST',
          bodyJson: newProfile,
        });
        return created.user;
      }
      // Conflict – email already exists; fetch again
      if (e instanceof ApiError && e.status === 409) {
        const retry = await apiRequest<{ user: UserProfile }>('/v1/me');
        return retry.user;
      }
      // Propagate other errors
      throw e;
    }
  };

  const fetchProfile = async (currentUser: AuthUser) => {
    setServerError(null);
    let loaded: UserProfile | null = null;
    try {
      loaded = await ensureProfile(currentUser);
      setProfile(loaded);
    } catch (e) {
      // Fallback to safe local profile on unexpected errors
      setProfile((prev) => prev ?? fallbackProfile(currentUser));
      setServerError(errorText(e));
    } finally {
      setProfileLoaded(true);
    }
    await syncGuestCacheToAccount(currentUser, loaded);
  }; {
    let loaded: UserProfile | null = null;
    setServerError(null);
    try {
      const data = await apiRequest<{ user: UserProfile }>('/v1/me');
      loaded = data.user;
      setProfile(data.user);
    } catch (e) {
      setProfile((prev) => prev ?? fallbackProfile(currentUser));
      setServerError(errorText(e));
    } finally {
      setProfileLoaded(true);
    }
    await syncGuestCacheToAccount(currentUser, loaded);
  };

  useEffect(() => {
    // Existing effect for authentication changes
    // Set up a periodic profile refresh to keep permissions up‑to‑date.
    const REFRESH_INTERVAL_MS = 5 * 60 * 1000; // 5 minutes
    const timerId = setInterval(() => {
      if (user) {
        // Silent refresh; ignore errors as they'll be handled in refreshProfile.
        refreshProfile().catch(() => {});
      }
    }, REFRESH_INTERVAL_MS);
    return () => clearInterval(timerId);
  }, [user]);

  // Original effect handling Logto auth state changes
  useEffect(() => {
    if (logtoLoading) {
      setLoading(true);
      return;
    }

    if (!isAuthenticated) {
      setAuthTokenProvider(null);
      setUser(null);
      setProfile(null);
      setProfileLoaded(false);
      setServerError(null);
      setLoading(false);
      return;
    }

    const getApiAccessToken = async (forceRefresh = false): Promise<string | null> => {
      if (!forceRefresh) {
        return (await getAccessToken()) ?? null;
      }
      if (!refreshInFlightRef.current) {
        refreshInFlightRef.current = (async () => {
          await clearAccessToken();
          return (await getAccessToken()) ?? null;
        })().finally(() => {
          refreshInFlightRef.current = null;
        });
      }
      return refreshInFlightRef.current;
    };

    setAuthTokenProvider(getApiAccessToken);

    let cancelled = false;
    (async () => {
      try {
        const claims = await getIdTokenClaims();
        if (cancelled) return;
        const currentUser: AuthUser = {
          uid: claims?.sub || '',
          email: claims?.email ?? null,
          displayName: claims?.name ?? claims?.username ?? null,
          emailVerified: claims?.email_verified === true,
          photoURL: claims?.picture ?? null,
        };
        setUser(currentUser);
        setGuestMode(false);
        const cachedCatalog = readCachedCatalog();
        if (cachedCatalog && !queryClient.getQueryData(['catalog'])) {
          queryClient.setQueryData(['catalog'], cachedCatalog, { updatedAt: 0 });
        }
        setProfileLoaded(false);
        setProfile((prev) => (prev?.uid === currentUser.uid ? prev : fallbackProfile(currentUser)));
        setLoading(false);
        await fetchProfile(currentUser);
      } catch {
        if (!cancelled) {
          setLoading(false);
        }
      }
    })();

    return () => {
      cancelled = true;
    };
  }, [isAuthenticated, logtoLoading]);

  const refreshProfile = async () => {
    if (user) await fetchProfile(user);
  };

  const updateProfile = async (patch: Record<string, unknown>) => {
    const data = await apiRequest<{ user: UserProfile }>('/v1/me', {
      method: 'PATCH',
      bodyJson: patch,
    });
    setProfile(data.user);
    setProfileLoaded(true);
  };

  const signIn = async () => {
    await logtoSignIn(getCallbackUrl());
  };

  const signOut = async () => {
    setAuthTokenProvider(null);
    queryClient.removeQueries({ queryKey: ['catalog'] });
    setProfile(null);
    setProfileLoaded(false);
    setServerError(null);
    setGuestMode(false);
    await logtoSignOut(getPostSignOutUrl());
  };

  const deleteAccount = async () => {
    await apiRequest('/v1/me', { method: 'DELETE' });
    await signOut();
  };

  const isStaff = atLeast(profile?.role, 'moderator');
  const isAdmin = atLeast(profile?.role, 'admin');
  const atLeastRole = (min: Role) => atLeast(profile?.role, min);

  return (
    <AuthContext.Provider
      value={{
        user,
        profile,
        guestProfile,
        profileLoaded,
        loading,
        authError: logtoError?.message ?? null,
        serverError,
        isAdmin,
        isStaff,
        guestMode,
        setGuestMode,
        updateGuestProfile,
        resetGuestProfile,
        atLeastRole,
        signIn,
        signOut,
        refreshProfile,
        updateProfile,
        deleteAccount,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
};

export const useAuth = () => useContext(AuthContext);
