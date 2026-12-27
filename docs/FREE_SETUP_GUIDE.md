# ParkPing — 100% Free Setup & Community Printing Guide

This guide walks you through deploying **every single piece of ParkPing for $0/month with NO credit card required**.

| Component | Free Service | Limits (More Than Enough for Community Drives) | Card Required? |
| --- | --- | --- | --- |
| Push Notifications | Firebase Cloud Messaging (**Spark** plan) | Unlimited FCM messages | **No** |
| Backend API | Cloudflare Workers (**Free** tier) | 100,000 requests/day | **No** |
| Database | Cloudflare D1 SQLite (**Free** tier) | 5 GB storage, 5M reads/day, 100k writes/day | **No** |
| Scanner Web App | Cloudflare Pages or GitHub Pages | Free HTTPS & custom/subdomains | **No** |
| Android App Distribution | GitHub Releases (signed APK) | Free downloads, no `$25` Play Store fee | **No** |

> **Golden rule:** If a page ever asks you to upgrade to **Blaze**, **Paid**, or enter a credit card, stop — you do **not** need it for ParkPing.

---

## 1. Free Firebase Spark Setup (FCM Push Only)

ParkPing uses Firebase **strictly for FCM HTTP v1 push notifications** (no Firestore, no Auth, no Cloud Functions, no Blaze plan).

### Step 1.1 — Create a Spark (Free) Firebase Project
1. Go to [Firebase Console](https://console.firebase.google.com/) and sign in with a Google account.
2. Click **Add project** (e.g., `parkping-community`).
3. Keep it on the **Spark (Free)** plan. (You can disable Google Analytics — it isn't needed.)
4. Open **Project Settings** (gear icon) → **Cloud Messaging** tab and confirm **Firebase Cloud Messaging API (V1)** is **Enabled**.

### Step 1.2 — Download `google-services.json` (Android App)
1. In **Project Settings → General → Your apps**, click the **Android** icon.
2. Enter package name: `com.parkping.app`.
3. Download `google-services.json`.
4. Place it at:
   ```text
   android/app/google-services.json
   ```
   *(Already ignored by `.gitignore` — never commit it to a public repo.)*

### Step 1.3 — Generate Service Account JSON (for Cloudflare Worker)
1. In **Project Settings → Service accounts**, click **Generate new private key** → **Generate key**.
2. Save the downloaded `.json` file safely outside your Git repository (never commit or share it!).
3. You will paste its contents into a **Cloudflare Worker secret** (`FIREBASE_SERVICE_ACCOUNT_JSON`) in Step 2.4 below.

> **Why this works without Cloud Functions:** ParkPing's Cloudflare Worker signs a short-lived RS256 OAuth2 JWT using Web Crypto (`backend/src/fcm.ts`), caches the Google access token, and calls the free FCM HTTP v1 REST API directly.

---

## 2. Free Cloudflare Workers + D1 Deployment (`backend/`)

1. Create a free account at [dash.cloudflare.com](https://dash.cloudflare.com/) — no credit card required for Workers Free or D1 Free.
2. Install dependencies and log in via Wrangler:
   ```bash
   cd backend
   npm install
   npx wrangler login
   ```
3. Create your free D1 SQLite database:
   ```bash
   npx wrangler d1 create parkping-db
   ```
   Copy the `database_id` printed in the terminal and update `[[d1_databases]]` in `backend/wrangler.toml`:
   ```toml
   [[d1_databases]]
   binding = "DB"
   database_name = "parkping-db"
   database_id = "<YOUR_DATABASE_ID>"
   ```
4. Apply the database schema (both locally if testing, and remotely for production):
   ```bash
   # Local test DB (optional)
   npx wrangler d1 execute parkping-db --local --file=./schema.sql

   # Production remote D1 DB
   npx wrangler d1 execute parkping-db --remote --file=./schema.sql
   ```
5. Store your Firebase service account JSON as an encrypted Worker secret (never in `wrangler.toml`!):
   ```bash
   npx wrangler secret put FIREBASE_SERVICE_ACCOUNT_JSON < /path/to/your-firebase-service-account.json
   ```
   *(If you skip this step, the Worker still runs cleanly for API testing and logs a safe skip message instead of crashing.)*
   
   Update `ALLOWED_ORIGINS` and `PUBLIC_WEB_BASE_URL` in `backend/wrangler.toml` once your scanner web URL is ready (use `*` only during initial local testing or open community installs):
   ```toml
   [vars]
   ALLOWED_ORIGINS = "https://parkping.pages.dev,https://ankitmanipalbs-hub.github.io"
   PUBLIC_WEB_BASE_URL = "https://parkping.pages.dev"
   ```
6. Run checks and deploy:
   ```bash
   npm run typecheck
   npm test
   npx wrangler deploy
   ```
   Note the deployed URL, e.g.:
   ```text
   https://parkping-api.<your-subdomain>.workers.dev
   ```

---

## 3. Free Scanner Web App Deployment (`web/`)

The scanner web app is a tiny, **strictly light-theme** static Vite bundle (**21.76 kB total gzipped**, system fonts only). You can host it for free on **either** Cloudflare Pages or GitHub Pages.

### First, build `web/`
```bash
cd web
npm install
npm run build
npm test
```
If your API lives on a separate origin (e.g., `https://parkping-api.<your-subdomain>.workers.dev`), pass `VITE_API_BASE` at build time:
```bash
VITE_API_BASE=https://parkping-api.<your-subdomain>.workers.dev npm run build
```

### Option A — Cloudflare Pages (Recommended: clean `/s/:stickerId` URLs!)
1. Go to **Cloudflare Dashboard → Workers & Pages → Create → Pages → Connect to Git** (or use **Direct Upload**).
2. Connect `https://github.com/ankitmanipalbs-hub/parkping`:
   - **Root directory:** `web`
   - **Build command:** `npm run build`
   - **Build output directory:** `dist`
   - **Environment variable:** `VITE_API_BASE=https://parkping-api.<your-subdomain>.workers.dev`
3. Cloudflare Pages automatically serves `index.html` for SPA routes so QR links like `https://parkping.pages.dev/s/abc123` open directly.
4. Or deploy directly from the terminal:
   ```bash
   npx wrangler pages deploy dist --project-name=parkping-web
   ```

### Option B — GitHub Pages (100% inside GitHub)
1. In [`ankitmanipalbs-hub/parkping`](https://github.com/ankitmanipalbs-hub/parkping), go to **Settings → Pages** and select **GitHub Actions** as the source (or publish the `web/dist` folder).
2. Because GitHub Pages serves static paths without server-side rewrites by default, ParkPing's scanner supports query-string routing (and subpath `/parkping/s/:stickerId`):
   ```text
   https://ankitmanipalbs-hub.github.io/parkping/?id=<stickerId>
   ```
3. You can preview the UI anywhere anytime with Demo Mode (including the collapsible **Demo: Owner Share Settings** toggle strip):
   ```text
   https://<your-site>/?demo=1
   ```

---

## 4. Free Android APK Distribution via GitHub Releases

You do **not** need a `$25` Google Play Developer account to share ParkPing with your community. Distribute signed APKs directly via **GitHub Releases**.

### Step 4.1 — Create a Release Keystore (one-time, keep offline & backed up!)
```bash
keytool -genkey -v \
  -keystore parkping-release.jks \
  -alias parkping \
  -keyalg RSA -keysize 2048 -validity 10000
```
Store `parkping-release.jks` safely (never commit it — `*.jks` is git-ignored). Keeping the same keystore lets users install future updates cleanly without uninstalling first.

### Step 4.2 — Build the APK
For quick testing / community preview:
```bash
cd android
./gradlew :app:assembleDebug
# Output: android/app/build/outputs/apk/debug/app-debug.apk
```
For production releases, configure signing credentials in `android/local.properties` or environment variables (never committed) and run:
```bash
./gradlew :app:assembleRelease
# Output: android/app/build/outputs/apk/release/app-release.apk
```

### Step 4.3 — Publish to GitHub Releases
1. Tag your version and push the tag, or create a release directly with `gh`:
   ```bash
   gh release create v1.0.0 \
     android/app/build/outputs/apk/release/app-release.apk \
     --title "ParkPing v1.0.0" \
     --notes "Initial forever-free release. Install the APK, open Tone Settings, enter your Worker URL, and print your sticker!"
   ```
2. Share the Releases URL (`https://github.com/ankitmanipalbs-hub/parkping/releases/latest`) with neighbors/volunteers.
3. On Android, users tap the `.apk`, allow **Install unknown apps** for their browser once, and install ParkPing.
4. First launch tips for reliable **ringing alerts**:
   - Allow **Notifications** permission (Android 13+).
   - Set **Battery optimization → Unrestricted** for ParkPing (especially on Xiaomi/MIUI, OnePlus/OxygenOS, Realme, Oppo, Vivo).
   - Open **Tone Settings** and tap **Test Incoming Ring** to verify sound & lock-screen wake-up!
5. Configure **What Info Is Shared on QR Scan (`shareSettings`)**:
   - During **Onboarding** (and per vehicle in **Edit Vehicle**), each driver independently picks what scanners can see/use: **Owner Name** *(off)*, **Vehicle Name** *(on)*, **License Plate** (`HIDDEN` / `MASKED` / `FULL`, default `MASKED`), **Note** *(on)*, **Community Label** *(on)*, **Normal Call** (`HIDDEN` / `ASK_FIRST` / `DIRECT`, default `ASK_FIRST`), **WhatsApp** (`HIDDEN` / `ASK_FIRST` / `DIRECT`, default `ASK_FIRST`), **Callback Request** *(on)*, **Live Chat** *(on)*, and optional **Emergency Contact** (`HIDDEN` / `DIRECT`, default `HIDDEN`).
   - Quick presets available: **Max Privacy**, **Balanced Ask-First**, and **Open Direct**, with a live **"What Scanners See"** preview card.

---

## 5. Printing & Windshield Placement Guide

Getting a sticker to scan reliably in bright sunlight, monsoon rain, and through tinted car glass comes down to three things: **contrast, matte finish, and placement**.

### Recommended Paper & Lamination
- **Print layout for community drives:** Use the **4-up A4 sheet** preset in **Sticker Studio** — it prints 4 stickers per A4 sheet with **dashed cut lines and corner crop marks**, cutting printing costs by 75% (₹5–₹15 per A4 sheet at any local print shop).
- **Large windshield / society gate cars:** Use **2-up A4 Large Windshield**.
- **Gift / single car sticker:** Use **4×6" Photo Sticker** or **3.5×2.5" Dashboard / Bike Card**.
- **Paper stock:** 180–250 GSM matte cardstock (or matte vinyl adhesive sheet for exterior/rear-glass use).
- **Lamination:** Always choose **Matte Lamination** — **never glossy**! Glossy lamination reflects the sky and trees directly across the QR modules, forcing scanners to tilt and hunt for focus.
- **Ink-saving mode:** For large neighborhood printing drives, pick the **CLASSIC_LOW_INK** template on white cardstock.

### QR Scanability Rules (Already Enforced by ParkPing)
- Error correction is locked to **Level H** (survives up to 30% damage, small raindrops, or dust).
- Keep the **white quiet zone** (`>= 4` modules wide) completely clear when trimming along the dashed cut lines.
- Use high-contrast dark palettes (**Obsidian**, **Deep Navy**, **Forest**, **Slate**, **Espresso**) — avoid light yellow/pastel dots.

### Windshield Placement Tips
- **Best spot:** **Lower-left corner of the front windshield** (curb/passenger side in India) or **lower corner of the rear windshield** — readable from waist/eye height without blocking the driver's line of sight.
- **Avoid wiper sweep & FASTag zone:** Don't overlap the FASTag RFID sticker or dark ceramic frit dot-matrix border at the windshield edge.
- **Tinted glass / dark sun film:**
  - If your glass is lightly tinted, stick the card facing **outward** pressed flat against the glass (a tiny gap causes double reflections).
  - If your car has **heavy dark tint**, use a **weatherproof matte vinyl exterior sticker** on the outside corner of the rear windshield, or place a **Dashboard Card** directly on the sunlit dashboard where a camera can see it clearly.
- **Test before driving off:** Walk back **1 meter (3 feet)** in bright daylight and scan your own sticker with both an Android and iPhone camera app before laminating a big batch!
