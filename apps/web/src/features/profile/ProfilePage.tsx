import React, { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Bell,
  LogIn,
  LogOut,
  RefreshCw,
  Settings as SettingsIcon,
  Shield,
  CloudOff,
} from 'lucide-react';
import { useAuth } from '../../lib/auth-context';
import { useSettings, type ThemeMode } from '../../lib/settings-context';
import { apiRequest, errorText, fetchCatalogWithCache, CATALOG_STALE_MS } from '../../lib/api-client';
import { localizedName, type Lang } from '../../lib/i18n';
import { LEVELS, type AppNotification } from '../../lib/models';
import { useToast } from '../../components/SanzarUI';
import { getGuestDictionaryCounts } from '../dictionary/dictionary-db';

export const ProfilePage: React.FC = () => {
  const { user, profile, guestProfile, isStaff, updateProfile, updateGuestProfile, signOut } = useAuth();
  const { lang, setLang, themeMode, setThemeMode, t } = useSettings();
  const navigate = useNavigate();
  const toast = useToast();
  const qc = useQueryClient();
  const isGuest = !user;
  const activeProfile = profile ?? guestProfile;

  const catQuery = useQuery({
    queryKey: ['catalog'],
    queryFn: fetchCatalogWithCache,
    enabled: !!user,
    staleTime: CATALOG_STALE_MS,
    retry: false,
  });

  const notifQuery = useQuery({
    queryKey: ['notifications'],
    queryFn: () => apiRequest<{ notifications: AppNotification[]; unread: number }>('/v1/notifications'),
    enabled: !!user,
    retry: false,
  });

  const [name, setName] = useState(activeProfile?.display_name || '');
  const [levelId, setLevelId] = useState(activeProfile?.level_id || '');
  const [nativeLang, setNativeLang] = useState<Lang>((activeProfile?.locale as Lang) || lang);
  const [institution, setInstitution] = useState(activeProfile?.institution || '');
  const [visibility, setVisibility] = useState<'public' | 'followers' | 'private'>(
    activeProfile?.profile_visibility || 'private'
  );
  const [saving, setSaving] = useState(false);
  const [guestCounts, setGuestCounts] = useState<{ savedCount: number; historyCount: number }>({
    savedCount: 0,
    historyCount: 0,
  });

  useEffect(() => {
    setNativeLang(lang);
  }, [lang]);

  useEffect(() => {
    if (!activeProfile) return;
    setName(activeProfile.display_name || '');
    setLevelId(activeProfile.level_id || '');
    setInstitution(activeProfile.institution || '');
    setVisibility(activeProfile.profile_visibility || 'private');
  }, [activeProfile]);

  useEffect(() => {
    if (isGuest) {
      void getGuestDictionaryCounts().then(setGuestCounts);
    }
  }, [isGuest]);

  const levels = catQuery.data?.catalog.levels?.length
    ? catQuery.data.catalog.levels
    : LEVELS.map((l) => ({
        id: l.id,
        name_en: l.name,
        name_bn: l.name_bn,
        name_zh: l.name_zh,
        name_id: l.name_id,
        name_ur: l.name_ur,
      }));

  const saveProfile = async (e: React.FormEvent) => {
    e.preventDefault();
    if (name.trim().length < 2) {
      toast(t('err.name'));
      return;
    }
    setSaving(true);
    try {
      if (isGuest) {
        updateGuestProfile({
          display_name: name.trim(),
          institution: institution.trim(),
          level_id: levelId || 'zh',
          locale: nativeLang,
          profile_visibility: visibility,
        });
        setLang(nativeLang);
        toast('Guest profile saved locally — will sync when you sign in');
      } else {
        await updateProfile({
          display_name: name.trim(),
          institution: institution.trim(),
          ...(levelId ? { level_id: levelId } : {}),
          locale: nativeLang,
          profile_visibility: visibility,
        });
        setLang(nativeLang);
        toast(t('saved'));
      }
    } catch (err) {
      toast(errorText(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="max-w-3xl mx-auto space-y-6">
      <div className="flex items-center justify-between gap-3">
        <h1 className="text-2xl font-extrabold">{isGuest ? 'Guest Profile' : t('profile')}</h1>
        <div className="flex items-center gap-2">
          {catQuery.data?.offline && (
            <span className="sanzar-pill gap-1">
              <CloudOff className="w-3.5 h-3.5" /> {t('offline')}
            </span>
          )}
          <Link
            to="/settings"
            className="sanzar-pill gap-1.5 hover:text-sanzar-primary transition"
          >
            <SettingsIcon className="w-3.5 h-3.5" /> {t('settings')}
          </Link>
        </div>
      </div>

      {isGuest && (
        <div className="sanzar-card p-4 bg-sanzar-primarySoft/60 border-sanzar-primary/25 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-start gap-2.5 text-xs text-sanzar-text2">
            <RefreshCw className="w-4 h-4 text-sanzar-primary shrink-0 mt-0.5" />
            <div>
              <p className="font-bold text-sanzar-text">Temporary Guest Profile (Local Cache Active)</p>
              <p className="mt-0.5">
                Customize your profile and use the Dictionary freely ({guestCounts.savedCount} saved words,{' '}
                {guestCounts.historyCount} history items cached). Everything syncs automatically when you sign in.
              </p>
            </div>
          </div>
          <Link
            to="/login"
            className="px-4 py-2 rounded-xl bg-sanzar-primary text-sanzar-onPrimary font-bold text-xs inline-flex items-center gap-1.5 shrink-0"
          >
            <LogIn className="w-3.5 h-3.5" /> {t('signIn')} &amp; Sync
          </Link>
        </div>
      )}

      {/* Header Card */}
      <div className="sanzar-card p-4 sm:p-5 flex flex-wrap sm:flex-nowrap items-center gap-3 sm:gap-4">
        <div className="w-16 h-16 rounded-full bg-sanzar-primarySoft text-sanzar-primary font-black text-2xl flex items-center justify-center shrink-0">
          {(activeProfile?.display_name || user?.email || 'G')[0].toUpperCase()}
        </div>
        <div className="min-w-0 flex-1">
          <h2 className="font-bold text-lg truncate">{activeProfile?.display_name || user?.email || 'Guest Learner'}</h2>
          <p className="text-sm text-sanzar-muted truncate">
            {isGuest ? 'Guest session · Not signed in yet' : profile?.email || user?.email}
          </p>
          <div className="flex flex-wrap gap-2 mt-1.5">
            {isGuest && (
              <span className="sanzar-pill bg-sanzar-primarySoft text-sanzar-primary border-sanzar-primary/25">
                Guest Mode
              </span>
            )}
            {levelId && (
              <span className="sanzar-pill">
                {localizedName(levels.find((l) => l.id === levelId), lang, levelId)}
              </span>
            )}
            {isStaff && <span className="sanzar-pill published">{profile?.role}</span>}
          </div>
        </div>
        {isStaff && (
          <Link
            to="/admin"
            className="sanzar-pill gap-1.5 text-sanzar-primary hover:opacity-90 shrink-0"
          >
            <Shield className="w-3.5 h-3.5" /> {t('adminDashboard')}
          </Link>
        )}
      </div>

      {/* Edit Profile Form */}
      <form onSubmit={saveProfile} className="sanzar-card p-6 space-y-4">
        <h2 className="font-bold text-base">{t('editProfile')}</h2>
        <div className="grid sm:grid-cols-2 gap-4">
          <label className="block space-y-1 text-xs font-semibold text-sanzar-text2">
            <span>{t('name')}</span>
            <input
              value={name}
              onChange={(e) => setName(e.target.value)}
              maxLength={60}
              className="sanzar-input text-sm"
            />
          </label>
          <label className="block space-y-1 text-xs font-semibold text-sanzar-text2">
            <span>{t('class')}</span>
            <select
              value={levelId}
              onChange={(e) => setLevelId(e.target.value)}
              className="sanzar-input text-sm"
            >
              <option value="">—</option>
              {levels.map((l) => (
                <option key={l.id} value={l.id}>
                  {localizedName(l, lang, l.id)}
                </option>
              ))}
            </select>
          </label>
          <label className="block space-y-1 text-xs font-semibold text-sanzar-text2">
            <span>{lang === 'bn' ? 'মাতৃভাষা' : lang === 'zh' ? '母语' : lang === 'id' ? 'Bahasa Ibu' : lang === 'ur' ? 'مادری زبان' : 'Native Language'}</span>
            <select
              value={nativeLang}
              onChange={(e) => setNativeLang(e.target.value as Lang)}
              className="sanzar-input text-sm"
            >
              <option value="bn">বাংলা (Bangla)</option>
              <option value="en">English</option>
              <option value="zh">中文 (Chinese)</option>
              <option value="id">Bahasa Indonesia</option>
              <option value="ur">اردو (Urdu)</option>
            </select>
          </label>
          <label className="block space-y-1 text-xs font-semibold text-sanzar-text2">
            <span>{t('institution')}</span>
            <input
              value={institution}
              onChange={(e) => setInstitution(e.target.value)}
              maxLength={100}
              className="sanzar-input text-sm"
            />
          </label>
          <label className="block space-y-1 text-xs font-semibold text-sanzar-text2">
            <span>{t('visibility')}</span>
            <select
              value={visibility}
              onChange={(e) => setVisibility(e.target.value as 'public' | 'followers' | 'private')}
              className="sanzar-input text-sm"
            >
              <option value="public">{t('visPublic')}</option>
              <option value="followers">{t('visFollowers')}</option>
              <option value="private">{t('visPrivate')}</option>
            </select>
          </label>
        </div>
        <button
          type="submit"
          disabled={saving}
          className="px-5 py-2.5 rounded-xl bg-sanzar-primary text-sanzar-onPrimary font-semibold text-sm disabled:opacity-50"
        >
          {saving ? '…' : t('save')}
        </button>
      </form>

      {/* App Settings (Language & Theme) */}
      <div className="sanzar-card p-6 space-y-4">
        <h2 className="font-bold text-base">{t('settings')}</h2>
        <div className="grid sm:grid-cols-2 gap-4">
          <label className="block space-y-1 text-xs font-semibold text-sanzar-text2">
            <span>{t('language')}</span>
            <select
              value={lang}
              onChange={(e) => {
                const v = e.target.value as Lang;
                setLang(v);
                setNativeLang(v);
                if (user) {
                  void updateProfile({ locale: v }).catch(() => {});
                } else {
                  updateGuestProfile({ locale: v });
                }
              }}
              className="sanzar-input text-sm"
            >
              <option value="bn">বাংলা</option>
              <option value="en">English</option>
              <option value="zh">中文</option>
              <option value="id">Bahasa Indonesia</option>
              <option value="ur">اردو (Urdu)</option>
            </select>
          </label>
          <label className="block space-y-1 text-xs font-semibold text-sanzar-text2">
            <span>{t('theme')}</span>
            <select
              value={themeMode}
              onChange={(e) => setThemeMode(e.target.value as ThemeMode)}
              className="sanzar-input text-sm"
            >
              <option value="light">{t('themeLight')}</option>
              <option value="dark">{t('themeDark')}</option>
            </select>
          </label>
        </div>
      </div>

      {/* Notifications Summary (signed-in users) */}
      {user && (
      <div className="sanzar-card p-6 space-y-3">
        <div className="flex items-center justify-between">
          <h2 className="font-bold text-base flex items-center gap-2">
            <Bell className="w-4 h-4 text-sanzar-primary" /> {t('notifications')}
          </h2>
          {(notifQuery.data?.unread ?? 0) > 0 && (
            <button
              type="button"
              onClick={async () => {
                qc.setQueryData<{ notifications: AppNotification[]; unread: number }>(['notifications'], (prev) =>
                  prev ? { notifications: prev.notifications.map((n) => ({ ...n, read: true })), unread: 0 } : prev
                );
                try {
                  await apiRequest('/v1/notifications/read', { method: 'POST', bodyJson: {} });
                } catch {
                  await notifQuery.refetch();
                  toast(t('err.generic'));
                }
              }}
              className="text-xs font-semibold text-sanzar-primary hover:underline"
            >
              {t('markAllRead')}
            </button>
          )}
        </div>
        {(notifQuery.data?.notifications.length ?? 0) === 0 ? (
          <p className="text-xs text-sanzar-muted">{t('noNotifications')}</p>
        ) : (
          <div className="space-y-2 max-h-60 overflow-y-auto">
            {notifQuery.data!.notifications.slice(0, 10).map((n) => (
              <button
                key={n.id}
                type="button"
                onClick={async () => {
                  if (n.read) return;
                  qc.setQueryData<{ notifications: AppNotification[]; unread: number }>(['notifications'], (prev) => {
                    if (!prev) return prev;
                    const next = prev.notifications.map((x) => (x.id === n.id ? { ...x, read: true } : x));
                    return { notifications: next, unread: next.filter((x) => !x.read).length };
                  });
                  try {
                    await apiRequest('/v1/notifications/read', { method: 'POST', bodyJson: { id: n.id } });
                  } catch {
                    await notifQuery.refetch();
                  }
                }}
                className={`w-full text-left p-3 rounded-xl text-xs transition flex items-start gap-2 ${
                  n.read ? 'bg-sanzar-surface2/60' : 'bg-sanzar-primarySoft/70 border border-sanzar-primary/25'
                }`}
              >
                {!n.read && <span className="w-2 h-2 rounded-full bg-sanzar-primary shrink-0 mt-1" />}
                <div className="min-w-0 flex-1">
                  <p className="font-bold">{n.title}</p>
                  {n.body && <p className="text-sanzar-muted mt-0.5">{n.body}</p>}
                </div>
              </button>
            ))}
          </div>
        )}
      </div>
      )}

      {/* Sign Out / Legal Shortcut */}
      <div className="sanzar-card p-4 flex flex-wrap items-center justify-between gap-3">
        {user ? (
          <button
            onClick={async () => {
              await signOut();
              navigate('/');
            }}
            className="px-5 py-2.5 rounded-xl border border-sanzar-border font-semibold text-sm flex items-center gap-2 hover:bg-sanzar-surface2 transition"
          >
            <LogOut className="w-4 h-4" /> {t('signOut')}
          </button>
        ) : (
          <Link
            to="/login"
            className="px-5 py-2.5 rounded-xl bg-sanzar-primary text-sanzar-onPrimary font-semibold text-sm inline-flex items-center gap-2"
          >
            <LogIn className="w-4 h-4" /> {t('signIn')} &amp; Sync
          </Link>
        )}
        <div className="flex items-center gap-3 text-xs font-semibold text-sanzar-muted">
          <Link to="/settings" className="hover:text-sanzar-primary hover:underline">
            {t('settings')}
          </Link>
          <span>·</span>
          <Link to="/privacy-policy" className="hover:text-sanzar-primary hover:underline">
            Privacy Policy
          </Link>
          <span>·</span>
          <Link to="/terms-and-conditions" className="hover:text-sanzar-primary hover:underline">
            Terms
          </Link>
        </div>
      </div>
    </div>
  );
};
