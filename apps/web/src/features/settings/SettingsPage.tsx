import React, { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import {
  ChevronRight,
  Database,
  FileText,
  Globe,
  LogIn,
  LogOut,
  Mail,
  Moon,
  RefreshCw,
  Settings as SettingsIcon,
  ShieldCheck,
  Sun,
  Trash2,
  User as UserIcon,
  AlertTriangle,
} from 'lucide-react';
import { useAuth } from '../../lib/auth-context';
import { useSettings, type ThemeMode } from '../../lib/settings-context';
import { type Lang } from '../../lib/i18n';
import { errorText } from '../../lib/api-client';
import { BrandMark, Modal, useToast } from '../../components/SanzarUI';
import {
  clearGuestDictionaryData,
  getGuestDictionaryCounts,
} from '../dictionary/dictionary-db';

const SUPPORT_EMAIL = 'support@sanzar.org';

export const SettingsPage: React.FC = () => {
  const {
    user,
    profile,
    guestProfile,
    updateProfile,
    updateGuestProfile,
    resetGuestProfile,
    signOut,
    deleteAccount,
  } = useAuth();
  const { lang, setLang, themeMode, setThemeMode, t } = useSettings();
  const navigate = useNavigate();
  const toast = useToast();

  const isGuest = !user;
  const activeProfile = profile ?? guestProfile;

  const [guestCounts, setGuestCounts] = useState<{ savedCount: number; historyCount: number }>({
    savedCount: 0,
    historyCount: 0,
  });
  const [clearingCache, setClearingCache] = useState(false);
  const [deleteOpen, setDeleteOpen] = useState(false);
  const [deleteConfirmText, setDeleteConfirmText] = useState('');
  const [deleting, setDeleting] = useState(false);

  useEffect(() => {
    document.title = 'Settings — SANZAR';
    if (isGuest) {
      void getGuestDictionaryCounts().then(setGuestCounts);
    }
  }, [isGuest]);

  const handleLanguageChange = (nextLang: Lang) => {
    setLang(nextLang);
    if (user) {
      void updateProfile({ locale: nextLang }).catch(() => {});
    } else {
      updateGuestProfile({ locale: nextLang });
    }
  };

  const handleClearLocalCache = async () => {
    setClearingCache(true);
    try {
      await clearGuestDictionaryData();
      if (isGuest) {
        resetGuestProfile();
        setGuestCounts({ savedCount: 0, historyCount: 0 });
      }
      toast('Local cache cleared');
    } catch {
      toast('Could not clear local cache');
    } finally {
      setClearingCache(false);
    }
  };

  const handleConfirmDeleteAccount = async () => {
    if (deleteConfirmText.trim().toUpperCase() !== 'DELETE') return;
    setDeleting(true);
    try {
      await deleteAccount();
      toast('Your account has been permanently deleted.');
      setDeleteOpen(false);
      navigate('/');
    } catch (err) {
      toast(errorText(err));
    } finally {
      setDeleting(false);
    }
  };

  return (
    <div className="max-w-3xl mx-auto space-y-6 pb-6">
      <div className="flex items-center justify-between gap-3">
        <div className="flex items-center gap-2.5">
          <div className="w-10 h-10 rounded-2xl bg-sanzar-primarySoft text-sanzar-primary flex items-center justify-center shrink-0">
            <SettingsIcon className="w-5 h-5" />
          </div>
          <div>
            <h1 className="text-2xl font-extrabold leading-tight">{t('settings')}</h1>
            <p className="text-xs text-sanzar-muted">Preferences, account sync, privacy &amp; legal information</p>
          </div>
        </div>
      </div>

      {/* Account / Guest Dummy Profile & Sync Card */}
      <div className="sanzar-card p-5 space-y-4">
        <div className="flex flex-wrap sm:flex-nowrap items-center justify-between gap-4">
          <div className="flex items-center gap-3.5 min-w-0">
            <div className="w-12 h-12 rounded-full bg-sanzar-primarySoft text-sanzar-primary font-black text-lg flex items-center justify-center shrink-0">
              {(activeProfile?.display_name || user?.email || 'G')[0].toUpperCase()}
            </div>
            <div className="min-w-0">
              <div className="flex items-center gap-2 flex-wrap">
                <p className="font-bold text-base truncate">
                  {activeProfile?.display_name || user?.email || 'Guest Learner'}
                </p>
                {isGuest ? (
                  <span className="sanzar-pill text-[11px] bg-sanzar-primarySoft text-sanzar-primary border-sanzar-primary/25">
                    Guest Profile
                  </span>
                ) : (
                  <span className="sanzar-pill published text-[11px]">Synced</span>
                )}
              </div>
              <p className="text-xs text-sanzar-muted truncate">
                {isGuest
                  ? 'Cached locally on this device · Auto-syncs when you sign in'
                  : user?.email || profile?.email}
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2 shrink-0">
            <Link
              to="/profile"
              className="px-3.5 py-2 rounded-xl border border-sanzar-border bg-sanzar-surface2 text-xs font-semibold hover:text-sanzar-primary transition inline-flex items-center gap-1.5"
            >
              <UserIcon className="w-3.5 h-3.5" /> {isGuest ? 'Edit Guest Profile' : t('profile')}
            </Link>
            {isGuest && (
              <Link
                to="/login"
                className="px-3.5 py-2 rounded-xl bg-sanzar-primary text-sanzar-onPrimary text-xs font-bold inline-flex items-center gap-1.5 shadow-sm hover:opacity-95 transition"
              >
                <LogIn className="w-3.5 h-3.5" /> {t('signIn')} &amp; Sync
              </Link>
            )}
          </div>
        </div>

        {isGuest && (
          <div className="p-3.5 rounded-2xl bg-sanzar-primarySoft/50 border border-sanzar-primary/20 flex flex-wrap items-center justify-between gap-2 text-xs">
            <div className="flex items-center gap-2 text-sanzar-text2">
              <RefreshCw className="w-4 h-4 text-sanzar-primary shrink-0" />
              <span>
                Pending local sync: <strong className="text-sanzar-text">{guestCounts.savedCount}</strong> saved words
                &middot; <strong className="text-sanzar-text">{guestCounts.historyCount}</strong> history items
              </span>
            </div>
            <Link to="/dictionary" className="text-sanzar-primary font-bold hover:underline">
              Open Dictionary
            </Link>
          </div>
        )}
      </div>

      {/* Appearance & Language */}
      <div className="sanzar-card p-5 sm:p-6 space-y-4">
        <h2 className="font-bold text-base">Appearance &amp; Language</h2>
        <div className="grid sm:grid-cols-2 gap-4">
          <label className="block space-y-1.5 text-xs font-semibold text-sanzar-text2">
            <span className="inline-flex items-center gap-1.5">
              <Globe className="w-3.5 h-3.5 text-sanzar-primary" /> {t('language')}
            </span>
            <select
              value={lang}
              onChange={(e) => handleLanguageChange(e.target.value as Lang)}
              className="sanzar-input text-sm"
            >
              <option value="bn">বাংলা (Bangla)</option>
              <option value="en">English</option>
              <option value="zh">中文 (Chinese)</option>
              <option value="id">Bahasa Indonesia</option>
            </select>
          </label>

          <label className="block space-y-1.5 text-xs font-semibold text-sanzar-text2">
            <span className="inline-flex items-center gap-1.5">
              {themeMode === 'dark' ? (
                <Moon className="w-3.5 h-3.5 text-sanzar-primary" />
              ) : (
                <Sun className="w-3.5 h-3.5 text-sanzar-primary" />
              )}{' '}
              {t('theme')}
            </span>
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

      {/* Google Play Required Legal, Privacy & Safety Section */}
      <div className="sanzar-card p-5 sm:p-6 space-y-3">
        <div>
          <h2 className="font-bold text-base">Privacy, Legal &amp; Data Safety</h2>
          <p className="text-xs text-sanzar-muted mt-0.5">
            Required policies, Google Play Data Safety disclosures, and account deletion controls.
          </p>
        </div>

        <div className="divide-y divide-sanzar-border rounded-2xl border border-sanzar-border overflow-hidden bg-sanzar-surface2/40">
          <Link
            to="/privacy-policy"
            className="flex items-center justify-between gap-3 p-3.5 hover:bg-sanzar-surface2 transition"
          >
            <div className="flex items-center gap-3 min-w-0">
              <ShieldCheck className="w-5 h-5 text-sanzar-primary shrink-0" />
              <div className="min-w-0">
                <p className="text-sm font-bold text-sanzar-text">Privacy Policy &amp; Data Safety</p>
                <p className="text-xs text-sanzar-muted">How SANZAR collects, uses, and protects your data</p>
              </div>
            </div>
            <ChevronRight className="w-4 h-4 text-sanzar-muted shrink-0" />
          </Link>

          <Link
            to="/terms-and-conditions"
            className="flex items-center justify-between gap-3 p-3.5 hover:bg-sanzar-surface2 transition"
          >
            <div className="flex items-center gap-3 min-w-0">
              <FileText className="w-5 h-5 text-sanzar-primary shrink-0" />
              <div className="min-w-0">
                <p className="text-sm font-bold text-sanzar-text">Terms &amp; Conditions</p>
                <p className="text-xs text-sanzar-muted">Platform rules, community UGC guidelines &amp; AI disclaimers</p>
              </div>
            </div>
            <ChevronRight className="w-4 h-4 text-sanzar-muted shrink-0" />
          </Link>

          <Link
            to="/privacy-policy#account-deletion"
            className="flex items-center justify-between gap-3 p-3.5 hover:bg-sanzar-surface2 transition"
          >
            <div className="flex items-center gap-3 min-w-0">
              <Trash2 className="w-5 h-5 text-sanzar-primary shrink-0" />
              <div className="min-w-0">
                <p className="text-sm font-bold text-sanzar-text">Account &amp; Data Deletion Policy</p>
                <p className="text-xs text-sanzar-muted">How to delete your account or request partial data removal</p>
              </div>
            </div>
            <ChevronRight className="w-4 h-4 text-sanzar-muted shrink-0" />
          </Link>

          <a
            href={`mailto:${SUPPORT_EMAIL}`}
            className="flex items-center justify-between gap-3 p-3.5 hover:bg-sanzar-surface2 transition"
          >
            <div className="flex items-center gap-3 min-w-0">
              <Mail className="w-5 h-5 text-sanzar-primary shrink-0" />
              <div className="min-w-0">
                <p className="text-sm font-bold text-sanzar-text">Contact Support &amp; Privacy Team</p>
                <p className="text-xs text-sanzar-muted">{SUPPORT_EMAIL}</p>
              </div>
            </div>
            <ChevronRight className="w-4 h-4 text-sanzar-muted shrink-0" />
          </a>
        </div>
      </div>

      {/* Local Storage & Account Actions */}
      <div className="sanzar-card p-5 sm:p-6 space-y-4">
        <h2 className="font-bold text-base">Storage &amp; Account Management</h2>

        <div className="flex flex-wrap items-center justify-between gap-3 p-3.5 rounded-2xl border border-sanzar-border bg-sanzar-surface2/40">
          <div className="flex items-center gap-3 min-w-0">
            <Database className="w-5 h-5 text-sanzar-muted shrink-0" />
            <div>
              <p className="text-sm font-bold text-sanzar-text">Clear Local Dictionary Cache</p>
              <p className="text-xs text-sanzar-muted">
                {isGuest
                  ? 'Resets cached guest translations, saved words, and dummy guest profile on this device.'
                  : 'Clears cached offline translations on this device (your cloud-synced data remains safe).'}
              </p>
            </div>
          </div>
          <button
            type="button"
            disabled={clearingCache}
            onClick={() => void handleClearLocalCache()}
            className="px-3.5 py-2 rounded-xl border border-sanzar-border bg-sanzar-surface text-xs font-semibold hover:bg-sanzar-surface2 transition disabled:opacity-50 shrink-0"
          >
            {clearingCache ? 'Clearing…' : 'Clear Cache'}
          </button>
        </div>

        {user && (
          <div className="flex flex-wrap items-center justify-between gap-3 pt-2 border-t border-sanzar-border">
            <button
              type="button"
              onClick={async () => {
                await signOut();
                navigate('/');
              }}
              className="px-4 py-2.5 rounded-xl border border-sanzar-border font-semibold text-xs sm:text-sm inline-flex items-center gap-2 hover:bg-sanzar-surface2 transition"
            >
              <LogOut className="w-4 h-4" /> {t('signOut')}
            </button>

            <button
              type="button"
              onClick={() => {
                setDeleteConfirmText('');
                setDeleteOpen(true);
              }}
              className="px-4 py-2.5 rounded-xl border border-sanzar-danger/40 bg-sanzar-danger/10 text-sanzar-danger font-semibold text-xs sm:text-sm inline-flex items-center gap-2 hover:bg-sanzar-danger/15 transition"
            >
              <Trash2 className="w-4 h-4" /> Delete Account
            </button>
          </div>
        )}
      </div>

      {/* App Version & Brand Footer */}
      <div className="sanzar-card p-4 flex items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <BrandMark size={34} />
          <div className="leading-tight">
            <p className="font-extrabold text-sm">SANZAR</p>
            <p className="text-[11px] text-sanzar-muted">{t('tagline')}</p>
          </div>
        </div>
        <span className="sanzar-pill text-[11px]">v1.1.0</span>
      </div>

      {/* In-App Delete Account Confirmation Modal */}
      {deleteOpen && (
        <Modal title="Delete SANZAR Account" onClose={() => !deleting && setDeleteOpen(false)}>
          <div className="space-y-4 text-sm text-sanzar-text2">
            <div className="p-3.5 rounded-xl bg-sanzar-danger/10 border border-sanzar-danger/30 text-sanzar-danger flex items-start gap-2.5">
              <AlertTriangle className="w-5 h-5 shrink-0 mt-0.5" />
              <p className="text-xs leading-relaxed">
                This action is permanent. Your profile, saved vocabulary, translation history, exam attempts, and
                learning progress will be permanently removed.
              </p>
            </div>
            <label className="block space-y-1.5 text-xs font-semibold">
              <span>
                Type <code className="px-1.5 py-0.5 rounded bg-sanzar-surface2 font-bold">DELETE</code> to confirm:
              </span>
              <input
                value={deleteConfirmText}
                onChange={(e) => setDeleteConfirmText(e.target.value)}
                placeholder="DELETE"
                className="sanzar-input text-sm"
              />
            </label>
            <div className="flex items-center justify-end gap-2 pt-2">
              <button
                type="button"
                disabled={deleting}
                onClick={() => setDeleteOpen(false)}
                className="px-4 py-2 rounded-xl border border-sanzar-border text-xs font-semibold hover:bg-sanzar-surface2"
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={deleting || deleteConfirmText.trim().toUpperCase() !== 'DELETE'}
                onClick={() => void handleConfirmDeleteAccount()}
                className="px-4 py-2 rounded-xl bg-sanzar-danger text-white text-xs font-bold disabled:opacity-45"
              >
                {deleting ? 'Deleting…' : 'Permanently Delete Account'}
              </button>
            </div>
          </div>
        </Modal>
      )}
    </div>
  );
};
