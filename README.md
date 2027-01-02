# ParkPing

**100% free, privacy-first car QR sticker app** — built for community and social-work initiatives with **no subscriptions, no credit cards, no Play Store fees, and zero phone-number exposure**.

When someone needs a parked car moved (blocking an exit, lights left on, open window, towing risk, or a minor scratch), they scan the windshield QR code with any phone camera. A crisp, **light-theme web page opens instantly with zero app install**. They can drop their number for a **callback**, start an **anonymous live chat**, or request a call — and the car owner's Android phone **rings immediately with a selectable car-themed alert tone** and lock-screen action buttons.

> **Forever-free cost breakdown:** `$0 / month` · `$0` setup · No credit card required anywhere.
> - **Backend:** Cloudflare Workers Free Tier + D1 SQLite Free Tier
> - **Push Alerts:** Firebase Cloud Messaging (FCM) on Spark (Free) Plan
> - **Scanner Web App:** Cloudflare Pages or GitHub Pages
> - **Android Distribution:** Signed APKs via [GitHub Releases](https://github.com/ankitmanipalbs-hub/parkping/releases) (no `$25` Play Store fee)
>
> **Repository:** <https://github.com/ankitmanipalbs-hub/parkping>
> **Application Built by:** **Ankit Chauhan**

---

## Key Highlights

- **Per-User Granular Share Controls (`shareSettings`) & Privacy Modes**
  - Every user who installs/registers chooses **independently** what is visible and enabled when their QR code is scanned (during Onboarding and per vehicle in Edit Vehicle, with a live **"What Scanners See"** preview card):
    - Identity toggles: **Owner Name** *(default: off)*, **Vehicle Name** *(default: on)*, **License Plate** (`HIDDEN` / `MASKED` / `FULL` — *default: `MASKED`*), **Note** *(default: on)*, **Community Label** *(default: on)*
    - Contact channels: **Phone Call** (`HIDDEN` / `ASK_FIRST` / `DIRECT` — *default: `ASK_FIRST`*), **WhatsApp** (`HIDDEN` / `ASK_FIRST` / `DIRECT` — *default: `ASK_FIRST`*), **Allow Callback Requests** *(default: on)*, **Allow Anonymous Live Chat** *(default: on)*, **Emergency Contact** (`HIDDEN` / `DIRECT` — *default: `HIDDEN`*)
    - One-tap presets: **Max Privacy**, **Balanced Ask-First**, and **Open Direct**
  - Backward-compatible with legacy `contactMode` (`PRIVATE` / `ASK_FIRST` / `DIRECT`):
    - **Private:** Phone & WhatsApp stay hidden; scanners use callback requests or anonymous live chat.
    - **Ask First:** Scanners request call/WhatsApp access; you approve a **time-limited** grant (e.g., 15 minutes) or decline.
    - **Direct:** Optional mode showing `tel:` and pre-filled `wa.me` buttons when `ACTIVE`.
  - Strict API enforcement: turned-off fields are omitted/null on `GET /api/stickers/:id`, disabled callback/chat alerts are rejected on `POST /api/stickers/:id/alerts`, and `approvedActions` only returns channels not set to `HIDDEN`.
  - Instant sticker states: `ACTIVE`, `PAUSED`, or `REVOKED` (plus per-session blocking).
- **Ringing Car Alerts & Custom Car Tones (Android)**
  - Bypasses Android 8+ immutable notification-channel sound limits using a foreground ringing service (`CarAlertRingService`) + silent high-priority full-screen notification.
  - **5 built-in, offline synthesized car `.wav` tones** (zero copyright issues):
    1. `tone_car_horn.wav` — Friendly soft double car horn beep
    2. `tone_parking_sensor.wav` — Progressive parking radar beep-beep chime
    3. `tone_car_lock.wav` — Crisp double chirp key-fob sound
    4. `tone_modern_chime.wav` — Warm modern two-tone cabin chime
    5. `tone_hazard_urgent.wav` — Distinct pulsing alert for Towing / Emergency
  - Supports picking any **system ringtone** or **custom audio file** (`OpenDocument` with persistable URI permission), 1-tap audio preview, vibration patterns (*Double-Pulse*, *Continuous*, *Gentle*, *Off*), auto-stop timeout (15 / 30 / 45 / 60s), and optional **Urgent Alarm Override** (`USAGE_ALARM`).
  - Dedicated **lock-screen incoming alert screen** (`IncomingAlertActivity`) with *Call Back*, *WhatsApp*, *Open Chat*, *Coming in 2m*, *Approve Call (15m)*, and *Dismiss/Mute*.
- **Styled QR Sticker Studio & Printable PDFs**
  - Powered by ZXing (`Error Correction Level H`) with a strict `>= 4`-module white quiet zone and safe center emblem size (`<= 18%`).
  - **Module styles:** `SQUARE`, `ROUNDED`, `DOTS` · **Eye styles:** `SHARP`, `ROUNDED`, `PILL` · **Curated high-contrast palettes:** Obsidian, Deep Navy, Forest, Slate, Espresso · **Center emblems:** Car, Phone/Chat, Shield, None.
  - **6 modern templates:** `CLEAN_PEARL`, `HAZARD_AMBER`, `EMERALD_COMMUNITY`, `ROYAL_INDIGO`, `MIDNIGHT_CARBON`, `CLASSIC_LOW_INK`.
  - Editable headline presets, vehicle icons (`SEDAN`, `SUV`, `HATCHBACK`, `BIKE`, `EV`, `VAN`), mini license plate pill (full, BH-series masked, or hidden), optional society/community footer, and an optional offline vCard 3.0 toggle (with explicit privacy warning).
  - **300 DPI PDF & PNG export** with `PrintManager` support: **4-up A4** (with dashed cut lines & corner crop marks for cheap community drives), **2-up A4 Large Windshield**, **4×6" Photo Sticker**, and **3.5×2.5" Dashboard/Bike Card**.
  - Default ParkPing QR encodes only `https://parkping.propnexa.site/s/<stickerId>` — **never** a raw phone number.
- **Strictly Light-Theme Zero-Install Scanner Web App**
  - Always crisp, readable light theme (`color-scheme: light` — readable in bright daylight through a windshield; no dark-mode override).
  - Two focused tabs rendered per `shareSettings`: **Request Callback** (`allowCallbackRequest`, `+91` Indian 10-digit validation) and **Chat Here** (`allowLiveChat`, live anonymous polling chat with visibility backoff), plus a friendly fallback if both are turned off.
  - Context-aware **Call / WhatsApp / Emergency Call** controls rendered independently per `shareSettings` (`DIRECT` shown immediately, `ASK_FIRST` shows request button and auto-unlocks on approval, `HIDDEN` omitted).
  - Built-in **Demo Mode (`?demo=1`)** simulating callback ringing, owner replies, Ask-First approval, and live owner share-settings toggles without a backend.
  - Supports both `/s/:stickerId` and `?id=:stickerId` routes (GitHub Pages friendly) and ships with system fonts only for ultra-fast mobile loads.

---

## Architecture

```text
┌─────────────────────┐      HTTPS / REST       ┌──────────────────────────┐
│  Scanner Phone      │ ──────────────────────► │  Cloudflare Worker       │
│  (No app needed)    │   /s/:id or ?id=:id     │  (TypeScript API)        │
│  Light-Theme Web    │ ◄────────────────────── │  • CORS + payload caps   │
│  Pages / GH Pages   │   Callback / Live Chat  │  • Honeypot + D1 limits  │
└─────────────────────┘                         │  • Strict privacy gating │
                                                └────────────┬─────────────┘
                                                             │
                                      ┌──────────────────────┴────────────────────┐
                                      │                                           │
                                      ▼                                           ▼
                         ┌─────────────────────────┐                ┌──────────────────────────┐
                         │  Cloudflare D1 (SQLite) │                │  Firebase Cloud Messaging│
                         │  owners, stickers,      │                │  (Spark Free, HTTP v1)   │
                         │  sessions, messages,    │                │  Web Crypto RS256 JWT    │
                         │  rate_limits            │                │  Data-only urgent push   │
                         └─────────────────────────┘                └────────────┬─────────────┘
                                                                                 │
                                                                                 ▼
                                                                    ┌──────────────────────────┐
                                                                    │  Owner Android App       │
                                                                    │  (Kotlin + Compose M3)   │
                                                                    │  • CarAlertRingService   │
                                                                    │  • IncomingAlertActivity │
                                                                    │  • StyledQrRenderer      │
                                                                    │  • StickerPdfExporter    │
                                                                    └──────────────────────────┘
```

### Repository Layout

```text
ParkPing/
├── android/          # Native Kotlin + Jetpack Compose Android app (com.parkping.app)
├── backend/          # Cloudflare Worker (TypeScript) + D1 schema + FCM HTTP v1 sender
├── web/              # Vite + TypeScript strictly light-theme scanner web app
├── docs/
│   └── FREE_SETUP_GUIDE.md   # Complete zero-cost deployment & printing guide
├── .gitignore
└── README.md
```

### Shared API Contract Summary

| Visibility | Method & Path | Purpose |
| --- | --- | --- |
| Public | `GET /api/stickers/:stickerId` | Public vehicle card metadata (`directActions` only if `ACTIVE` & `DIRECT`) |
| Public | `POST /api/stickers/:stickerId/alerts` | Create callback request, message, or call-access request (`website` honeypot + D1 rate limit: max 5 alerts / 10 min per IP+sticker) |
| Public | `GET /api/sessions/:sessionId?token=...` | Fetch session status, messages, and `approvedActions` (only when `APPROVED`, unexpired, and token hash matches) |
| Public | `POST /api/sessions/:sessionId/messages` | Send anonymous follow-up chat message |
| Public | `POST /api/sessions/:sessionId/request-call` | Request temporary call/WhatsApp access (`ASK_FIRST` mode) |
| Owner | `POST /api/owners/register` | Register owner profile & receive Bearer token + recovery code |
| Owner | `PUT /api/owners/fcm-token` | Update device FCM registration token |
| Owner | `GET / POST /api/owner/stickers` | List or create car QR stickers |
| Owner | `PATCH / DELETE /api/owner/stickers/:stickerId` | Update mode/status/details or delete sticker |
| Owner | `GET /api/owner/sessions` | View incoming alerts & chat threads |
| Owner | `POST /api/owner/sessions/:sessionId/reply` | Reply anonymously to scanner |
| Owner | `POST /api/owner/sessions/:sessionId/call-decision` | `APPROVE` (with duration) or `DENY` call access |
| Owner | `POST /api/owner/sessions/:sessionId/block` | Block an abusive session |

**Quick reasons:** `Blocking exit`, `Lights on`, `Towing / Emergency` *(URGENT)*, `Window open`, `Minor scratch` *(URGENT)*, `Other`.

#### Granular Share Settings (`shareSettings`)

| Field | Values | Default | Effect on QR Scan (`GET /api/stickers/:id` & alerts) |
| --- | --- | --- | --- |
| `showOwnerName` | `boolean` | `false` | Shows `ownerDisplayName` only when `true` |
| `showVehicleName` | `boolean` | `true` | Shows `displayName` only when `true` |
| `showPlate` | `"HIDDEN"` \| `"MASKED"` \| `"FULL"` | `"MASKED"` | Hides, masks (incl. BH-series), or shows full plate |
| `showNote` | `boolean` | `true` | Shows owner note only when `true` |
| `showCommunityLabel` | `boolean` | `true` | Shows community/society label only when `true` |
| `showPhoneCall` | `"HIDDEN"` \| `"ASK_FIRST"` \| `"DIRECT"` | `"ASK_FIRST"` | Controls `telUrl` visibility & approved grant access |
| `showWhatsApp` | `"HIDDEN"` \| `"ASK_FIRST"` \| `"DIRECT"` | `"ASK_FIRST"` | Controls `whatsappUrl` visibility & approved grant access |
| `allowCallbackRequest` | `boolean` | `true` | Enables/rejects `CALLBACK_REQUEST` alerts & Callback tab |
| `allowLiveChat` | `boolean` | `true` | Enables/rejects `MESSAGE` alerts & Chat Here tab |
| `showEmergencyContact` | `"HIDDEN"` \| `"DIRECT"` | `"HIDDEN"` | Shows optional `emergencyTelUrl` pill when `ACTIVE` & `"DIRECT"` |

---

## Quick Start

> For step-by-step zero-cost production deployment (Cloudflare, Firebase Spark, GitHub Pages, GitHub Releases APK, and sticker printing), see **[docs/FREE_SETUP_GUIDE.md](docs/FREE_SETUP_GUIDE.md)**.

### 1. Backend (`backend/`)

Requires Node.js 20+.

```bash
cd backend
npm install
npm run typecheck
npm test
# Local dev server (gracefully skips FCM if service-account secret is unset):
npx wrangler dev
```

### 2. Scanner Web App (`web/`)

Requires Node.js 20+.

```bash
cd web
npm install
npm run dev
# Open http://localhost:5173/?demo=1 to preview Demo Mode + Owner Share Settings toggles!

# Tests & production build (21.76 kB total gzipped):
npm test
npm run build
```

### 3. Android App (`android/`)

Requires JDK 21 and Android SDK (API 35 platform / `minSdk = 26`).  
The project builds cleanly **even without `google-services.json`** (the `google-services` plugin is guarded until you drop in your own Firebase config), and includes an interactive local demo mode out of the box.

```bash
cd android
./gradlew testDebugUnitTest :app:assembleDebug --no-daemon
# Verified: 20/20 JVM unit tests passing
# Output APK: android/app/build/outputs/apk/debug/app-debug.apk
```

To enable real push notifications, place your Firebase `google-services.json` in `android/app/google-services.json` (git-ignored) and configure your deployed Worker URL in the app's **Tone & Server Settings** screen.

---

## Security & Privacy Notes

- **Never commit secrets:** `google-services.json`, Firebase service-account JSON keys, `.dev.vars`, and signing keystores (`*.jks`) are already excluded via `.gitignore`.
- **Owner & session tokens** are generated via CSPRNG and stored as **SHA-256 hashes** in D1.
- **Anti-spam protections:** hidden `website` honeypot input, strict request-body caps, and per-IP + per-sticker D1 rate limiting (5 alerts / 10 minutes).
- **Phone number masking:** Indian plates including BH-series are supported (e.g., `KA 01 AB 1234` → `KA 01 •• 1234`).

---

## License & Community Use

Built as an open, zero-cost community tool to help drivers reach each other respectfully without putting personal phone numbers on windshields. Feel free to fork, print 4-up A4 sticker sheets for your apartment complex, college campus, or neighborhood parking drive, and adapt it for your community.
