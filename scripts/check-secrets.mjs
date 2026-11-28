#!/usr/bin/env node
/**
 * Secret & Sensitive-Config Guard
 * Usage:
 *   node scripts/check-secrets.mjs          # scan all git-tracked files
 *   node scripts/check-secrets.mjs --staged # scan only staged files (for pre-commit hook)
 */
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';

const stagedOnly = process.argv.includes('--staged');

const FORBIDDEN_FILE_PATTERNS = [
  /(^|\/)\.env(\..+)?$/i,
  /(^|\/)\.dev\.vars(\..+)?$/i,
  /(^|\/)apps\/api\/wrangler\.toml$/i,
  /(^|\/)CREDENTIALS_AND_KEYS\.txt$/i,
  /client_secret.*\.json$/i,
  /service[-_]?account.*\.json$/i,
  /firebase-adminsdk.*\.json$/i,
  /(^|\/)google-services\.json$/i,
  /(^|\/)GoogleService-Info\.plist$/i,
  /(^|\/)firebase_options\.dart$/i,
  /(^|\/)(local|secrets|key)\.properties$/i,
  /\.(jks|keystore|pem|key|p12|pfx)$/i,
];

const ALLOWED_TEMPLATE_SUFFIX = /\.example(\.[^/]+)?$/i;

const SECRET_PATTERNS = [
  { name: 'Google/Firebase API Key', regex: /AIza[0-9A-Za-z\-_]{35}/ },
  { name: 'Google OAuth Client Secret', regex: /GOCSPX-[0-9A-Za-z\-_]+/ },
  { name: 'OpenAI/Anthropic Secret Key', regex: /sk-[A-Za-z0-9\-_]{20,}/ },
  { name: 'GitHub Token', regex: /(ghp_[A-Za-z0-9]{36}|github_pat_[A-Za-z0-9_]{22,})/ },
  { name: 'AWS Access Key', regex: /AKIA[0-9A-Z]{16}/ },
  { name: 'Slack Token', regex: /xox[baprs]-[A-Za-z0-9\-]+/ },
  { name: 'Private Key Block', regex: /-----BEGIN (RSA |EC |DSA |OPENSSH |PGP )?PRIVATE KEY-----/ },
];

const SKIP_EXTENSIONS = new Set([
  '.png', '.jpg', '.jpeg', '.gif', '.webp', '.ico', '.pdf', '.zip',
  '.jar', '.apk', '.aab', '.ttf', '.otf', '.woff', '.woff2', '.mp4',
  '.mp3', '.wav', '.svg',
]);

function getFiles() {
  const args = stagedOnly
    ? ['diff', '--cached', '--name-only', '--diff-filter=ACM']
    : ['ls-files'];
  const out = execFileSync('git', args, { encoding: 'utf8' });
  return out.split(/\r?\n/).map((s) => s.trim()).filter(Boolean);
}

const files = getFiles();
const violations = [];

for (const file of files) {
  const norm = file.replace(/\\/g, '/');

  if (!ALLOWED_TEMPLATE_SUFFIX.test(norm)) {
    for (const pat of FORBIDDEN_FILE_PATTERNS) {
      if (pat.test(norm)) {
        violations.push(`FORBIDDEN FILE: ${norm}`);
        break;
      }
    }
  }

  if (norm === 'scripts/check-secrets.mjs') continue;
  if (SKIP_EXTENSIONS.has(path.extname(norm).toLowerCase())) continue;
  if (!fs.existsSync(file) || fs.statSync(file).isDirectory()) continue;

  const content = fs.readFileSync(file, 'utf8');
  const lines = content.split(/\r?\n/);
  for (let i = 0; i < lines.length; i++) {
    for (const rule of SECRET_PATTERNS) {
      if (rule.regex.test(lines[i])) {
        violations.push(`SECRET MATCH (${rule.name}): ${norm}:${i + 1}`);
      }
    }
  }
}

if (violations.length > 0) {
  console.error('\n[SECRET GUARD] Commit/check blocked! Found sensitive items:\n');
  for (const v of violations) console.error(`  - ${v}`);
  console.error('\nMove secrets into gitignored local files (.env.local, .dev.vars, local.properties, wrangler.toml) before committing.\n');
  process.exit(1);
}

console.log(`[SECRET GUARD] Passed (${files.length} files scanned, 0 issues).`);
