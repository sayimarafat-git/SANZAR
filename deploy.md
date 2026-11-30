# Deployment Guide

## Prerequisites
- GitHub repository (already set up)
- Cloudflare account with Workers and API token
- Node.js, Flutter, and Android SDK installed locally (optional for manual builds)

## Steps to Deploy

1. **Push code to GitHub**
   - Ensure your local `main` branch is up to date.
   - Commit any local changes:
     ```bash
     git add .
     git commit -m "Your commit message"
     git push origin main
     ```

2. **GitHub Actions CI/CD**
   - The workflow in `.github/workflows/ci-cd.yml` runs automatically on each push to `main`.
   - It builds the web app and API tests, then deploys the Cloudflare Worker on pushes to `main`.
   - Set `VITE_API_BASE`, `VITE_LOGTO_ENDPOINT`, and `VITE_LOGTO_APP_ID` for the web build.
   - Web sign-in uses Logto's OIDC opaque access token, so the Logto Free plan does not need a custom API resource.

3. **Cloudflare Worker Configuration**
   - Ensure the following variables are set as **GitHub repository secrets** (Settings → Secrets → Actions):
     - `CLOUDFLARE_API_TOKEN` (or `WRANGLER_API_TOKEN`) – Cloudflare API token with Workers permissions.
     - `CLOUDFLARE_ACCOUNT_ID` (or `WRANGLER_ACCOUNT_ID`) – your Cloudflare account ID.
     - The workflow fails visibly if the token or account ID is missing; it does not report a skipped deployment as successful.
   - The deployment workflow generates `apps/api/wrangler.toml` from `apps/api/wrangler.example.toml`.
     It requires `API_CUSTOM_DOMAIN`, `D1_DATABASE_ID`, `LOGTO_ISSUER`, `LOGTO_JWKS_URL`,
     `ALLOWED_ORIGINS`, and `RELEASE_REPO` as GitHub repository secrets.
     In `userinfo` mode, the Worker validates each opaque access token through the Logto OIDC
     UserInfo endpoint (`/oidc/me`). This avoids requiring a custom API resource on Logto Free.
   - The Worker configuration defines the API route and D1 binding:
     ```toml
     name = "sanzar-api"
     compatibility_date = "2024-09-01"

     [[routes]]
     pattern = "/*"
     service = "api"
     ```
   - `SUPER_ADMIN_EMAILS` is a Cloudflare Worker secret; `ALLOWED_ORIGINS` is a comma-separated
     list of allowed browser origins.

4. **Optional Front‑end Deployments**
   - If you want the admin UI hosted on Vercel or Netlify, add the corresponding token as a secret (`VERCEL_TOKEN` or `NETLIFY_TOKEN`) and uncomment the relevant step in the GitHub Actions workflow.

5. **Verify Deployment**
   - After a successful run, the API will be live at the Cloudflare subdomain assigned to your Worker (e.g., `https://<your‑worker‑subdomain>.workers.dev`).
   - Test the endpoint with:
     ```bash
     curl https://<your‑worker‑subdomain>.workers.dev/v1/health
     ```
   - The response should be `{"status":"ok"}`.

## Troubleshooting
- **Flutter not found**: Ensure the `flutter` binary is in the runner’s `PATH`. The workflow installs Flutter automatically.
- **Android SDK missing**: The workflow installs the required platforms and build‑tools.
- **Deployment fails**: Check the GitHub Actions logs for detailed error messages. Verify that the Cloudflare secrets are correctly set and that the `wrangler.toml` route matches your Worker.

---

*This guide assumes the repository has already been created and authentication tokens are configured. Follow the steps above to push your code and let the CI/CD pipeline handle the rest.*