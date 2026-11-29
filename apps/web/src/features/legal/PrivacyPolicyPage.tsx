import React, { useEffect } from 'react';
import { Link } from 'react-router-dom';
import {
  ShieldCheck,
  Database,
  Lock,
  Trash2,
  Users,
  Smartphone,
  Mail,
  FileText,
  ArrowLeft,
} from 'lucide-react';
import { BrandMark } from '../../components/SanzarUI';

const EFFECTIVE_DATE = 'November 29, 2026';
const SUPPORT_EMAIL = 'support@sanzar.org';

const DATA_SAFETY_ROWS = [
  {
    category: 'Personal Info',
    collected: 'Display name, email address, user ID, optional profile photo, institution, study group, language preference',
    purpose: 'Account creation, authentication (Logto OIDC), profile personalization, and cross-device sync',
    shared: 'Not sold; processed only by auth & hosting providers',
  },
  {
    category: 'App Activity & Learning Progress',
    collected: 'Study time, focus timer sessions, XP, streaks, achievements, exam attempts, saved vocabulary, flashcards, translation history',
    purpose: 'Core educational functionality, progress tracking, leaderboards, and personalized review',
    shared: 'Not shared with advertisers; leaderboard shows display name & XP per visibility settings',
  },
  {
    category: 'User-Generated Content',
    collected: 'Community posts, comments, poll votes, and optional file/image attachments',
    purpose: 'Peer learning community, Q&A discussions, and moderation safety',
    shared: 'Visible to other SANZAR users according to community features',
  },
  {
    category: 'AI Tutor & Language Inputs',
    collected: 'Questions, sentences, and vocabulary submitted to the AI Tutor, translation, and grammar tools',
    purpose: 'Generating language explanations, translations, and grammar feedback',
    shared: 'Sent to AI/translation processors solely to fulfill your request',
  },
  {
    category: 'App Info & Diagnostics',
    collected: 'Basic request logs, rate-limiting metadata, local theme/language preferences',
    purpose: 'Security, abuse prevention, reliability, and offline/local settings',
    shared: 'Processed by infrastructure provider (Cloudflare) for security & delivery',
  },
];

export const PrivacyPolicyPage: React.FC = () => {
  useEffect(() => {
    document.title = 'Privacy Policy — SANZAR';
    if (window.location.hash) {
      const target = document.getElementById(window.location.hash.slice(1));
      if (target) target.scrollIntoView({ behavior: 'smooth' });
    } else {
      window.scrollTo(0, 0);
    }
  }, []);

  return (
    <div className="max-w-4xl mx-auto py-4 sm:py-6 space-y-6">
      {/* Header Hero */}
      <div className="bg-hero-grad rounded-[24px] p-6 sm:p-8 text-white relative overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-4 mb-5">
          <Link
            to="/"
            className="inline-flex items-center gap-1.5 text-xs font-semibold text-white/80 hover:text-white transition"
          >
            <ArrowLeft className="w-4 h-4" /> Back to SANZAR
          </Link>
          <span className="px-3 py-1 rounded-full bg-white/15 border border-white/20 text-[11px] font-semibold tracking-wide">
            Effective Date: {EFFECTIVE_DATE}
          </span>
        </div>

        <div className="flex items-start gap-4">
          <BrandMark size={52} className="mt-0.5" />
          <div className="space-y-1.5">
            <div className="inline-flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wider text-sanzar-gold">
              <ShieldCheck className="w-4 h-4" /> Google Play & Web Privacy Notice
            </div>
            <h1 className="text-2xl sm:text-3xl font-extrabold tracking-tight">
              SANZAR Privacy Policy
            </h1>
            <p className="text-sm text-white/80 max-w-2xl leading-relaxed">
              This Privacy Policy explains how <strong>SANZAR</strong> (&ldquo;we,&rdquo; &ldquo;our,&rdquo; or
              &ldquo;us&rdquo;) collects, uses, stores, protects, and deletes information when you use the SANZAR web
              platform and the SANZAR Android mobile application distributed via Google Play.
            </p>
          </div>
        </div>
      </div>

      {/* Quick Navigation */}
      <nav aria-label="Privacy Policy sections" className="sanzar-card p-4 sm:p-5">
        <p className="text-xs font-bold uppercase tracking-wider text-sanzar-muted mb-3">Quick Navigation</p>
        <div className="flex flex-wrap gap-2 text-xs font-semibold">
          {[
            ['#overview', '1. Scope & Contact'],
            ['#data-collected', '2. Data Safety Summary'],
            ['#how-we-use', '3. How We Use Data'],
            ['#third-parties', '4. Third-Party Services'],
            ['#permissions', '5. Android Permissions'],
            ['#security', '6. Security & Retention'],
            ['#account-deletion', '7. Account & Data Deletion'],
            ['#children', '8. Children’s Privacy'],
            ['#rights', '9. Your Privacy Rights'],
            ['#changes', '10. Policy Updates'],
          ].map(([href, label]) => (
            <a
              key={href}
              href={href}
              className="px-3 py-1.5 rounded-xl border border-sanzar-border bg-sanzar-surface2 text-sanzar-text2 hover:text-sanzar-primary hover:border-sanzar-primary/40 transition"
            >
              {label}
            </a>
          ))}
        </div>
      </nav>

      {/* Main Legal Content */}
      <div className="sanzar-card p-6 sm:p-8 space-y-8 text-sm leading-relaxed text-sanzar-text2">
        <section id="overview" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text flex items-center gap-2">
            <ShieldCheck className="w-5 h-5 text-sanzar-primary shrink-0" />
            1. Scope & Developer Information
          </h2>
          <p>
            SANZAR is a Chinese language learning platform designed for students across web browsers and Android
            devices. It provides interactive dictionaries, HSK vocabulary tools, stroke-order practice, digital
            textbooks and notes, mock exams, flashcards, progress tracking, an AI language tutor, and a student
            learning community.
          </p>
          <p>
            <strong>Platform / App Name:</strong> SANZAR (Web &amp; Android App)
            <br />
            <strong>Privacy &amp; Data Protection Contact:</strong>{' '}
            <a href={`mailto:${SUPPORT_EMAIL}`} className="text-sanzar-primary font-semibold hover:underline">
              {SUPPORT_EMAIL}
            </a>
          </p>
          <p>
            You may browse select public learning content in <strong>Guest Mode</strong> without creating an account.
            In Guest Mode, local preferences (such as theme, interface language, and local study caches) are stored
            only on your device.
          </p>
        </section>

        <section id="data-collected" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text flex items-center gap-2">
            <Database className="w-5 h-5 text-sanzar-primary shrink-0" />
            2. Information We Collect (Google Play Data Safety Summary)
          </h2>
          <p>
            In accordance with Google Play&rsquo;s Data Safety requirements, the table below summarizes the types of data
            SANZAR collects, why we collect it, and how it is handled:
          </p>
          <div className="overflow-x-auto rounded-2xl border border-sanzar-border">
            <table className="w-full text-left border-collapse text-xs sm:text-sm">
              <thead>
                <tr className="bg-sanzar-surface2 text-sanzar-text border-b border-sanzar-border">
                  <th className="p-3 font-bold">Data Category</th>
                  <th className="p-3 font-bold">Data Collected</th>
                  <th className="p-3 font-bold">Purpose</th>
                  <th className="p-3 font-bold">Sharing Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-sanzar-border">
                {DATA_SAFETY_ROWS.map((row) => (
                  <tr key={row.category} className="align-top">
                    <td className="p-3 font-semibold text-sanzar-text whitespace-nowrap">{row.category}</td>
                    <td className="p-3">{row.collected}</td>
                    <td className="p-3">{row.purpose}</td>
                    <td className="p-3">{row.shared}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <p className="text-xs text-sanzar-muted">
            We do <strong>not</strong> collect precise GPS location, contacts, call logs, SMS messages, health data, or
            financial/payment card numbers directly inside the app, and we do <strong>not</strong> sell your personal
            information to third parties or data brokers.
          </p>
        </section>

        <section id="how-we-use" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text">3. How We Use Your Information</h2>
          <ul className="list-disc pl-5 space-y-1.5">
            <li>To authenticate your account securely and sync your learning progress across web and Android.</li>
            <li>To deliver dictionary lookups, HSK study decks, flashcards, quizzes, mock exams, and study analytics.</li>
            <li>To provide AI Tutor answers, grammar checks, and language translations requested by you.</li>
            <li>To enable community discussions, polls, moderation, and platform announcements.</li>
            <li>To maintain platform security, enforce community rules, prevent spam/abuse, and fix bugs.</li>
          </ul>
        </section>

        <section id="third-parties" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text">4. Data Sharing &amp; Third-Party Service Providers</h2>
          <p>
            We never sell or rent your personal data. We share limited data only with trusted service providers strictly
            necessary to operate SANZAR:
          </p>
          <ul className="list-disc pl-5 space-y-1.5">
            <li>
              <strong>Authentication (Logto OIDC):</strong> Handles secure sign-in, password/identity verification, and
              session tokens.
            </li>
            <li>
              <strong>Cloud Infrastructure (Cloudflare):</strong> Hosts the SANZAR API, database, and file storage, and
              protects the platform against DDoS and malicious traffic.
            </li>
            <li>
              <strong>AI &amp; Translation Providers:</strong> Receive only the text prompts or phrases you submit to
              the AI Tutor, grammar checker, or translator in order to generate responses.
            </li>
            <li>
              <strong>Legal Compliance:</strong> We may disclose information if required by applicable law, court
              order, or to protect the safety and rights of our users.
            </li>
          </ul>
        </section>

        <section id="permissions" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text flex items-center gap-2">
            <Smartphone className="w-5 h-5 text-sanzar-primary shrink-0" />
            5. Android App Permissions
          </h2>
          <p>The SANZAR Android app requests only the minimum permissions needed for its features:</p>
          <ul className="list-disc pl-5 space-y-1.5">
            <li>
              <strong>Internet &amp; Network State:</strong> Required to sign in, load study materials, sync progress,
              and access the AI Tutor and community.
            </li>
            <li>
              <strong>Photos / Media / File Picker (Optional):</strong> Used only when you explicitly choose to upload
              a profile picture or attach a study image/document in the community.
            </li>
            <li>
              <strong>Notifications (Optional, Android 13+):</strong> Used only if you opt in to receive study
              reminders, exam alerts, or platform announcements. You can disable this anytime in Android Settings.
            </li>
          </ul>
        </section>

        <section id="security" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text flex items-center gap-2">
            <Lock className="w-5 h-5 text-sanzar-primary shrink-0" />
            6. Data Security &amp; Retention
          </h2>
          <p>
            All data transmitted between your browser or Android device and SANZAR servers is{' '}
            <strong>encrypted in transit using HTTPS/TLS</strong>. We apply industry-standard access controls,
            token-based authentication, and role-based permissions to safeguard stored data.
          </p>
          <p>
            We retain your account and learning records for as long as your account remains active or as needed to
            provide the service. You may adjust your profile visibility (<em>Public</em>, <em>Followers</em>, or{' '}
            <em>Private</em>) at any time from your Profile settings.
          </p>
        </section>

        <section
          id="account-deletion"
          className="space-y-3 scroll-mt-24 p-5 rounded-2xl bg-sanzar-primarySoft/60 border border-sanzar-primary/25"
        >
          <h2 className="text-lg font-extrabold text-sanzar-text flex items-center gap-2">
            <Trash2 className="w-5 h-5 text-sanzar-primary shrink-0" />
            7. Account &amp; Data Deletion (Google Play Requirement)
          </h2>
          <p>
            You have the right to request permanent deletion of your SANZAR account and associated personal data at any
            time, without needing to reinstall the app:
          </p>
          <ol className="list-decimal pl-5 space-y-1.5">
            <li>
              <strong>Email Deletion Request:</strong> Send an email from your registered address to{' '}
              <a href={`mailto:${SUPPORT_EMAIL}?subject=SANZAR%20Account%20Deletion%20Request`} className="text-sanzar-primary font-bold hover:underline">
                {SUPPORT_EMAIL}
              </a>{' '}
              with the subject line <code>SANZAR Account Deletion Request</code> and your account email/display name.
            </li>
            <li>
              <strong>Partial Data Deletion:</strong> You can delete individual saved vocabulary items, translation
              history entries, or your own community posts and comments directly inside SANZAR, or request partial
              deletion by email without closing your account.
            </li>
          </ol>
          <p>
            <strong>What is deleted &amp; timeline:</strong> Verified deletion requests are processed within{' '}
            <strong>30 days</strong>. We permanently remove your profile (name, email, photo, institution), saved
            vocabulary, flashcards, translation history, exam attempts, XP/streaks, and personal notifications. Minimal
            security/audit logs or anonymized aggregate statistics may be retained briefly only where required for
            fraud prevention, abuse moderation, or legal compliance, and are purged automatically thereafter.
          </p>
        </section>

        <section id="children" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text flex items-center gap-2">
            <Users className="w-5 h-5 text-sanzar-primary shrink-0" />
            8. Children&rsquo;s Privacy
          </h2>
          <p>
            SANZAR is designed for language students, including secondary-school, university, and adult learners. We do
            not knowingly collect personal information from children under the age of <strong>13</strong> (or the
            minimum age of digital consent in your country, such as 16 in certain EEA jurisdictions) without verifiable
            parental, guardian, or school consent.
          </p>
          <p>
            If you are a parent or guardian and believe your child has provided personal information to SANZAR without
            your consent, please contact us at{' '}
            <a href={`mailto:${SUPPORT_EMAIL}`} className="text-sanzar-primary font-semibold hover:underline">
              {SUPPORT_EMAIL}
            </a>{' '}
            so we can promptly review and delete the information.
          </p>
        </section>

        <section id="rights" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text">9. Your Privacy Rights</h2>
          <p>Depending on your location (including GDPR, CCPA, and local privacy laws), you have the right to:</p>
          <ul className="list-disc pl-5 space-y-1.5">
            <li>Access and obtain a copy of the personal data we hold about you.</li>
            <li>Correct inaccurate or incomplete profile details directly in your Profile settings.</li>
            <li>Request deletion of your account or specific personal data.</li>
            <li>Control profile visibility and opt out of optional notifications.</li>
          </ul>
        </section>

        <section id="changes" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text flex items-center gap-2">
            <Mail className="w-5 h-5 text-sanzar-primary shrink-0" />
            10. Policy Updates &amp; Contact Us
          </h2>
          <p>
            We may update this Privacy Policy from time to time to reflect improvements to SANZAR or changes in legal
            or Google Play requirements. When we make material updates, we will update the Effective Date at the top of
            this page and, where appropriate, notify you in-app.
          </p>
          <p>
            For any privacy questions, data requests, or complaints, contact us at{' '}
            <a href={`mailto:${SUPPORT_EMAIL}`} className="text-sanzar-primary font-semibold hover:underline">
              {SUPPORT_EMAIL}
            </a>
            .
          </p>
        </section>

        {/* Cross-link Footer */}
        <div className="pt-5 border-t border-sanzar-border flex flex-wrap items-center justify-between gap-3 text-xs">
          <span className="text-sanzar-muted">© 2026 SANZAR — Learn Today, Lead Tomorrow</span>
          <Link
            to="/terms-and-conditions"
            className="inline-flex items-center gap-1.5 font-semibold text-sanzar-primary hover:underline"
          >
            <FileText className="w-4 h-4" /> Read Terms &amp; Conditions
          </Link>
        </div>
      </div>
    </div>
  );
};
