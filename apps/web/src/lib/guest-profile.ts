import type { UserProfile } from './models';

export const GUEST_UID = '__sanzar_guest__';
const GUEST_PROFILE_KEY = 'sanzar.guest.profile.v1';

export interface GuestProfile extends UserProfile {
  isGuest: true;
  dirty?: boolean;
  createdAt: number;
  updatedAt: number;
}

export function createDefaultGuestProfile(): GuestProfile {
  const now = Date.now();
  let locale: string | null = null;
  try {
    locale = localStorage.getItem('sanzar.lang');
  } catch {
    locale = null;
  }
  return {
    uid: GUEST_UID,
    email: null,
    display_name: 'Guest Learner',
    role: 'student',
    email_verified: false,
    level_id: 'zh',
    institution: '',
    locale: locale || 'en',
    profile_visibility: 'private',
    onboarding_completed: true,
    isGuest: true,
    dirty: false,
    createdAt: now,
    updatedAt: now,
  };
}

export function loadGuestProfile(): GuestProfile {
  try {
    const raw = localStorage.getItem(GUEST_PROFILE_KEY);
    if (!raw) {
      const fresh = createDefaultGuestProfile();
      localStorage.setItem(GUEST_PROFILE_KEY, JSON.stringify(fresh));
      return fresh;
    }
    const parsed = JSON.parse(raw) as Partial<GuestProfile>;
    const base = createDefaultGuestProfile();
    return {
      ...base,
      ...parsed,
      uid: GUEST_UID,
      role: 'student',
      isGuest: true,
    };
  } catch {
    return createDefaultGuestProfile();
  }
}

export function saveGuestProfile(patch: Partial<GuestProfile>, markDirty = true): GuestProfile {
  const current = loadGuestProfile();
  const next: GuestProfile = {
    ...current,
    ...patch,
    uid: GUEST_UID,
    role: 'student',
    isGuest: true,
    dirty: markDirty ? true : (patch.dirty ?? current.dirty ?? false),
    updatedAt: Date.now(),
  };
  try {
    localStorage.setItem(GUEST_PROFILE_KEY, JSON.stringify(next));
  } catch {
    // Ignore storage quota errors
  }
  return next;
}

export function clearGuestProfileDirty(): void {
  const current = loadGuestProfile();
  if (!current.dirty) return;
  saveGuestProfile({ dirty: false }, false);
}

export function resetGuestProfileStorage(): GuestProfile {
  const fresh = createDefaultGuestProfile();
  try {
    localStorage.setItem(GUEST_PROFILE_KEY, JSON.stringify(fresh));
  } catch {
    // Ignore
  }
  return fresh;
}
