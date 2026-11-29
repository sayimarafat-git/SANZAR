import React, { useEffect } from 'react';
import { Link } from 'react-router-dom';
import {
  FileText,
  Scale,
  UserCheck,
  MessageSquareWarning,
  Sparkles,
  Copyright,
  Ban,
  AlertTriangle,
  ShieldCheck,
  Mail,
  ArrowLeft,
} from 'lucide-react';
import { BrandMark } from '../../components/SanzarUI';

const EFFECTIVE_DATE = 'November 29, 2026';
const SUPPORT_EMAIL = 'support@sanzar.org';

export const TermsPage: React.FC = () => {
  useEffect(() => {
    document.title = 'Terms & Conditions — SANZAR';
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
              <Scale className="w-4 h-4" /> Platform &amp; Google Play Terms of Use
            </div>
            <h1 className="text-2xl sm:text-3xl font-extrabold tracking-tight">
              SANZAR Terms &amp; Conditions
            </h1>
            <p className="text-sm text-white/80 max-w-2xl leading-relaxed">
              Please read these Terms &amp; Conditions carefully before using the <strong>SANZAR</strong> web platform
              or Android mobile application. By accessing or using SANZAR, you agree to be bound by these Terms.
            </p>
          </div>
        </div>
      </div>

      {/* Quick Navigation */}
      <nav aria-label="Terms and Conditions sections" className="sanzar-card p-4 sm:p-5">
        <p className="text-xs font-bold uppercase tracking-wider text-sanzar-muted mb-3">Quick Navigation</p>
        <div className="flex flex-wrap gap-2 text-xs font-semibold">
          {[
            ['#acceptance', '1. Acceptance & Eligibility'],
            ['#accounts', '2. Accounts & Security'],
            ['#education-ai', '3. Educational & AI Tools'],
            ['#ugc', '4. Community & Moderation'],
            ['#acceptable-use', '5. Prohibited Conduct'],
            ['#ip', '6. Intellectual Property'],
            ['#google-play', '7. Google Play & Third Parties'],
            ['#disclaimers', '8. Disclaimers & Liability'],
            ['#termination', '9. Termination & Deletion'],
            ['#contact', '10. Changes & Contact'],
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
        <section id="acceptance" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text flex items-center gap-2">
            <UserCheck className="w-5 h-5 text-sanzar-primary shrink-0" />
            1. Acceptance of Terms &amp; Eligibility
          </h2>
          <p>
            These Terms &amp; Conditions (&ldquo;Terms&rdquo;) govern your access to and use of the{' '}
            <strong>SANZAR</strong> Chinese language learning platform, including our website, Android application,
            APIs, study library, dictionary, exams, AI Tutor, and community features (collectively, the
            &ldquo;Service&rdquo;).
          </p>
          <p>
            By creating an account, browsing as a guest, or installing the SANZAR Android app from Google Play, you
            confirm that you have read and agree to these Terms and our{' '}
            <Link to="/privacy-policy" className="text-sanzar-primary font-semibold hover:underline">
              Privacy Policy
            </Link>
            . If you are under 13 (or the minimum digital consent age in your country), you may only use SANZAR with the
            permission and supervision of a parent, legal guardian, or authorized school administrator.
          </p>
        </section>

        <section id="accounts" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text">2. Accounts, Sign-In &amp; Security</h2>
          <ul className="list-disc pl-5 space-y-1.5">
            <li>
              Authentication is provided through our identity provider (Logto OIDC). You are responsible for keeping
              your login credentials confidential and for all activity under your account.
            </li>
            <li>
              You agree to provide accurate, truthful profile information and not to impersonate any other person,
              teacher, or SANZAR staff member.
            </li>
            <li>
              Guest Mode allows limited exploration of SANZAR without cloud synchronization. Creating an account is
              required to sync progress, post in the community, or save flashcards across devices.
            </li>
          </ul>
        </section>

        <section id="education-ai" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text flex items-center gap-2">
            <Sparkles className="w-5 h-5 text-sanzar-primary shrink-0" />
            3. Educational Purpose &amp; AI-Generated Content Disclaimer
          </h2>
          <p>
            SANZAR provides Chinese language learning resources, including HSK vocabulary, dictionary entries, stroke
            guides, mock exams, translations, grammar insights, and an AI Tutor. These tools are provided strictly for{' '}
            <strong>educational and self-study purposes</strong>.
          </p>
          <ul className="list-disc pl-5 space-y-1.5">
            <li>
              <strong>AI Accuracy:</strong> AI-generated explanations, translations, and grammar suggestions may
              occasionally contain errors or nuances that differ from official textbooks. Always verify critical
              academic or exam information with official HSK or institutional materials.
            </li>
            <li>
              <strong>No Official Certification Guarantee:</strong> SANZAR is an independent learning platform and is
              not officially affiliated with Hanban/CLEC or any government examination board. Using SANZAR does not
              guarantee specific exam scores or academic outcomes.
            </li>
          </ul>
        </section>

        <section
          id="ugc"
          className="space-y-3 scroll-mt-24 p-5 rounded-2xl bg-sanzar-surface2/80 border border-sanzar-border"
        >
          <h2 className="text-lg font-extrabold text-sanzar-text flex items-center gap-2">
            <MessageSquareWarning className="w-5 h-5 text-sanzar-primary shrink-0" />
            4. User-Generated Content (UGC) &amp; Community Standards
          </h2>
          <p>
            SANZAR includes community discussions, polls, comments, and attachment sharing so students can help one
            another learn. In compliance with Google Play&rsquo;s User-Generated Content policies, you agree to follow
            strict community standards:
          </p>
          <ul className="list-disc pl-5 space-y-1.5">
            <li>
              <strong>Strictly Prohibited Content:</strong> You may not post, upload, or share content that is
              unlawful, hateful, harassing, abusive, bullying, sexually explicit, violent, self-harm related,
              spam/scam, misleading, or infringes third-party copyrights or privacy.
            </li>
            <li>
              <strong>Your Content License:</strong> You retain ownership of the original content you post, but you
              grant SANZAR a non-exclusive, worldwide, royalty-free license to display, host, and moderate your content
              within the platform.
            </li>
            <li>
              <strong>Moderation &amp; Reporting:</strong> Users can report objectionable posts or abusive behavior.
              SANZAR moderators reserve the right to hold, hide, remove any content, or suspend/block accounts that
              violate these rules, with or without prior notice.
            </li>
          </ul>
        </section>

        <section id="acceptable-use" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text flex items-center gap-2">
            <Ban className="w-5 h-5 text-sanzar-primary shrink-0" />
            5. Prohibited Conduct
          </h2>
          <p>You agree not to:</p>
          <ul className="list-disc pl-5 space-y-1.5">
            <li>Scrape, crawl, bulk-download, or redistribute SANZAR&rsquo;s dictionary datasets, books, or exams.</li>
            <li>Reverse-engineer, decompile, or attempt to extract source code or bypass security/rate limits.</li>
            <li>Abuse the AI Tutor, translation APIs, or exam system using automated bots or scripts.</li>
            <li>Upload malware, malicious links, or files that disrupt the Service for other students.</li>
          </ul>
        </section>

        <section id="ip" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text flex items-center gap-2">
            <Copyright className="w-5 h-5 text-sanzar-primary shrink-0" />
            6. Intellectual Property
          </h2>
          <p>
            All SANZAR trademarks, including the <strong>SANZAR</strong> name, the <strong>SA Calligraphy</strong> logo
            and brand marks, UI design, software code, and original curated study materials are the intellectual
            property of SANZAR or its licensors. We grant you a limited, personal, non-transferable, revocable license
            to use the Service for non-commercial personal study.
          </p>
        </section>

        <section id="google-play" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text">7. Google Play Distribution &amp; Third-Party Links</h2>
          <p>
            If you download the SANZAR Android app from Google Play, your use of the app is also subject to the Google
            Play Terms of Service. Google LLC is not responsible for providing maintenance, support, or warranty for
            SANZAR.
          </p>
          <p>
            SANZAR may contain links to external educational resources. We do not control or endorse third-party
            websites and are not responsible for their content or privacy practices.
          </p>
        </section>

        <section id="disclaimers" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text flex items-center gap-2">
            <AlertTriangle className="w-5 h-5 text-sanzar-primary shrink-0" />
            8. Disclaimers &amp; Limitation of Liability
          </h2>
          <p>
            The Service is provided on an <strong>&ldquo;AS IS&rdquo;</strong> and{' '}
            <strong>&ldquo;AS AVAILABLE&rdquo;</strong> basis without warranties of any kind, whether express or
            implied, including merchantability, fitness for a particular purpose, or uninterrupted availability.
          </p>
          <p>
            To the maximum extent permitted by applicable law, SANZAR and its operators shall not be liable for any
            indirect, incidental, special, consequential, or punitive damages, or any loss of data, study progress, or
            profits arising from your use of or inability to use the Service.
          </p>
        </section>

        <section id="termination" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text">9. Suspension, Termination &amp; Account Deletion</h2>
          <p>
            We may suspend or terminate your access to SANZAR if you violate these Terms, abuse community spaces, or
            engage in conduct harmful to other learners or platform security.
          </p>
          <p>
            You may stop using SANZAR at any time and request permanent deletion of your account and data as described
            in our{' '}
            <Link to="/privacy-policy#account-deletion" className="text-sanzar-primary font-semibold hover:underline">
              Account &amp; Data Deletion Policy
            </Link>
            .
          </p>
        </section>

        <section id="contact" className="space-y-3 scroll-mt-24">
          <h2 className="text-lg font-extrabold text-sanzar-text flex items-center gap-2">
            <Mail className="w-5 h-5 text-sanzar-primary shrink-0" />
            10. Changes to These Terms &amp; Contact Us
          </h2>
          <p>
            We may revise these Terms periodically as SANZAR grows or as Google Play and legal requirements evolve.
            Continued use of the Service after updated Terms are posted constitutes acceptance of the revised Terms.
          </p>
          <p>
            If you have questions about these Terms, please contact us at{' '}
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
            to="/privacy-policy"
            className="inline-flex items-center gap-1.5 font-semibold text-sanzar-primary hover:underline"
          >
            <ShieldCheck className="w-4 h-4" /> Read Privacy Policy
          </Link>
        </div>
      </div>
    </div>
  );
};
