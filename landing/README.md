# GpTMax landing site

Static, dependency-free landing page + privacy policy for GpTMax. This is the
site to attach as the **Privacy Policy URL** in Google Play Console
(Policy → App content → Privacy policy) — Play requires a working,
non-repository-hosted URL.

## What's here

| File | Purpose |
|---|---|
| `index.html` | Product landing page (English + Arabic section) |
| `privacy-policy.html` | Full privacy policy (English + Arabic summary) |
| `vercel.json` | Vercel config: clean URLs (`/privacy-policy`), security headers |
| `.nojekyll` | Tells GitHub Pages to serve the files as-is, with no Jekyll step |

No build step, no external fonts/CDN/tracker — the site itself makes zero
third-party requests, matching the app's privacy posture. All internal links
use relative `*.html` paths so the same files work on GitHub Pages AND Vercel.

## GitHub Pages (automatic — the default)

The bundled workflow (`.github/workflows/deploy-landing.yml`) publishes this
directory to GitHub Pages on every change to `landing/**`; no account, token,
or console click is needed. After the first successful run:

- Site: `https://tibatechapp-ship-it.github.io/GpTMax/`
- Privacy policy: `https://tibatechapp-ship-it.github.io/GpTMax/privacy-policy.html`

Paste the privacy-policy URL into **Play Console → Policy → App content →
Privacy policy**. If Actions or Pages are disabled for the repository, use the
Vercel path below instead.

## Vercel (one-click import, preferred for a custom domain)

1. Sign in at [vercel.com](https://vercel.com) with the GitHub account that
   owns `tibatechapp-ship-it/GpTMax` (or invite the org).
2. **Add New… → Project → Import Git Repository** → select `GpTMax`.
3. Configure:
   - **Root Directory:** `landing`
   - **Framework Preset:** Other (static) — no build command, no output dir override needed
   - Project name suggestion: `gptmax-site`
4. **Deploy.** Vercel watches the repo, so future changes to `landing/`
   redeploy automatically.
5. Copy the production URL (e.g. `https://gptmax-site.vercel.app`) and verify:
   - `/` renders the landing page
   - `/privacy-policy` (clean URL) and `/privacy-policy.html` both render
6. In **Google Play Console → Policy → App content → Privacy policy**, paste:
   `https://<your-vercel-domain>/privacy-policy`

### CLI alternative

```bash
npx vercel --prod          # from inside landing/  (needs `vercel login` once)
```

Any Vercel token used for automation must be scoped and stored outside the
repository — never committed.
