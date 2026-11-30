// sync-thumbnails.mjs
// Script to update book cover_image URLs in the D1 database without downloading full files.
// It fetches the manifest API, builds thumbnail URLs from the GitHub release repo,
// and updates the `books` table accordingly.

import fetch from 'node-fetch'; // ensure node-fetch is available in the environment

const MANIFEST_URL = 'https://api.sanzar.pro/v1/resources/manifest';
const REPO_RAW_BASE = 'https://raw.githubusercontent.com/sayimarafat-git/SANZAR-Release/master';

async function main() {
  // 1. Get the catalog manifest
  const resp = await fetch(MANIFEST_URL);
  if (!resp.ok) throw new Error(`Failed to fetch manifest: ${resp.status}`);
  const data = await resp.json();
  const books = data.books;

  // 2. For each book, construct thumbnail URL based on known folder structure.
  // Assuming each book resides in a folder named after its title (slugified) with
  // a thumbnail named `thumbnail.jpg` or `thumbnail_<index>.jpg`.
  // Adjust the pattern if your repo uses a different naming convention.
  const updates = [];
  for (const book of books) {
    // slugify title for folder name (replace spaces and special chars)
    const slug = book.title.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/(^-|-$)/g, '');
    const thumbUrl = `${REPO_RAW_BASE}/${slug}/thumbnail.jpg`;
    updates.push({ id: book.id, url: thumbUrl });
  }

  // 3. Update D1 DB via the worker admin endpoint.
  // The worker exposes a POST /v1/admin/sql endpoint (example) that runs a batch.
  // Replace with your actual admin endpoint if different.
  const adminUrl = 'https://api.sanzar.pro/v1/admin/sql';
  const token = process.env.ADMIN_TOKEN; // set your admin JWT or API token
  if (!token) throw new Error('ADMIN_TOKEN env var not set');

  const sqlStatements = updates.map(u => `UPDATE books SET cover_image = '${u.url}' WHERE id = '${u.id}';`).join('\n');
  const adminResp = await fetch(adminUrl, {
    method: 'POST',
    headers: { 'Content-Type': 'application/sql', 'Authorization': `Bearer ${token}` },
    body: sqlStatements,
  });
  if (!adminResp.ok) throw new Error(`Admin update failed: ${adminResp.status}`);
  console.log('Cover images updated successfully');
}

main().catch(e => { console.error(e); process.exit(1); });
