import React, { Suspense, lazy } from 'react';
import { Routes, Route, Navigate } from 'react-router-dom';
import { Layout } from '../components/Layout';
import { LoadingState } from '../components/SanzarUI';

const HomePage = lazy(() => import('../features/home/HomePage').then((m) => ({ default: m.HomePage })));
const LibraryPage = lazy(() => import('../features/library/LibraryPage').then((m) => ({ default: m.LibraryPage })));
const DictionaryPage = lazy(() => import('../features/dictionary/DictionaryPage').then((m) => ({ default: m.DictionaryPage })));
const LearnPage = lazy(() => import('../features/learning/LearnPage').then((m) => ({ default: m.LearnPage })));
const ExamsPage = lazy(() => import('../features/exams/ExamsPage').then((m) => ({ default: m.ExamsPage })));
const ProgressPage = lazy(() => import('../features/progress/ProgressPage').then((m) => ({ default: m.ProgressPage })));
const CommunityPage = lazy(() => import('../features/community/CommunityPage').then((m) => ({ default: m.CommunityPage })));
const ProfilePage = lazy(() => import('../features/profile/ProfilePage').then((m) => ({ default: m.ProfilePage })));
const AuthPage = lazy(() => import('../features/auth/AuthPage').then((m) => ({ default: m.AuthPage })));
const CallbackPage = lazy(() => import('../features/auth/CallbackPage').then((m) => ({ default: m.CallbackPage })));
const AdminDashboard = lazy(() => import('../features/admin/AdminDashboard').then((m) => ({ default: m.AdminDashboard })));
const PrivacyPolicyPage = lazy(() => import('../features/legal/PrivacyPolicyPage').then((m) => ({ default: m.PrivacyPolicyPage })));
const TermsPage = lazy(() => import('../features/legal/TermsPage').then((m) => ({ default: m.TermsPage })));
const SettingsPage = lazy(() => import('../features/settings/SettingsPage').then((m) => ({ default: m.SettingsPage })));

export const AppRouter: React.FC = () => {
  return (
    <Suspense fallback={<LoadingState />}>
      <Routes>
        {/* OIDC Sign-in Callback */}
        <Route path="/callback" element={<CallbackPage />} />

        {/* Admin Dashboard with its own sticky sidebar shell */}
        <Route path="/admin/*" element={<AdminDashboard />} />

        {/* Student App */}
        <Route path="/" element={<Layout />}>
          <Route index element={<HomePage />} />
          <Route path="library" element={<LibraryPage />} />
          <Route path="dictionary" element={<DictionaryPage />} />
          <Route path="learn" element={<LearnPage mode="root" />} />
          <Route path="learn/book/:bookId" element={<LearnPage mode="book" />} />
          <Route path="learn/chapter/:bookId/:chapterId" element={<LearnPage mode="chapter" />} />
          <Route path="learn/resource/:resourceId" element={<LearnPage mode="resource" />} />
          <Route path="exams" element={<ExamsPage />} />
          <Route path="exams/:examId" element={<ExamsPage view="run" />} />
          <Route path="attempts/:attemptId" element={<ExamsPage view="result" />} />
          <Route path="progress" element={<ProgressPage />} />
          <Route path="community" element={<CommunityPage />} />
          <Route path="tutor" element={<Navigate to="/" replace />} />
          <Route path="profile" element={<ProfilePage />} />
          <Route path="settings" element={<SettingsPage />} />
          <Route path="login" element={<AuthPage mode="login" />} />
          <Route path="register" element={<AuthPage mode="register" />} />
          <Route path="forgot-password" element={<AuthPage mode="forgot" />} />
          <Route path="privacy-policy" element={<PrivacyPolicyPage />} />
          <Route path="privacy" element={<PrivacyPolicyPage />} />
          <Route path="terms-and-conditions" element={<TermsPage />} />
          <Route path="terms" element={<TermsPage />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Route>
      </Routes>
    </Suspense>
  );
};
