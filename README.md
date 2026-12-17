# WPS Audit Pro — Rooted Android Wi-Fi Security Tester

Test your own Wi-Fi routers for WPS vulnerabilities. Built for authorized home auditing only.

| Screen | What it shows |
|--------|---------------|
| ![Home](docs/screenshots/home.png) | Scan for nearby Wi-Fi networks and see which ones have WPS enabled. |
| ![Scan](docs/screenshots/scan.png) | WPS capability, lockout status, and config methods per network. |
| ![Audit](docs/screenshots/audit-success.png) | Live PIN testing progress, matched PIN, router details, timestamps. |
| ![Report](docs/screenshots/audit-success-report.png) | Exportable HTML/JSON audit report with attempts, lockouts, and timestamps. |

---

## ⚠️ Authorized Use Only

Test **only** routers you own or have explicit permission to test. Do not test networks that belong to others.

This app respects WPS lockout protections: if a router locks WPS after failed attempts, the app stops immediately and will not try to bypass it.

---

## Download & Install

1. Download the latest `app-debug.apk` from the Releases section.
2. Transfer it to your rooted Android device.
3. Install it (enable "Install from unknown sources" if prompted).
4. Open the app and grant **root (Superuser/Magisk)** access when asked.

**Requirements:**
- Rooted Android device (tested on Redmi Note 4, Android 10)
- Wi-Fi interface named `wlan0`
- Root granted to the app

---

## How to Use

### Step 1: Scan for networks
Open the app and tap **Scan networks**. The app uses root-level `iw` scanning to find nearby Wi-Fi networks and check which ones advertise WPS.

### Step 2: Select your router
Pick the router you want to test from the list. You'll see its SSID, BSSID, signal strength, and whether WPS is configured or locked.

### Step 3: Choose a test method
- **Targeted audit:** Try a specific PIN, common default PINs, vendor-derived PINs, or a small imported list.
- **Brute Force:** Tests a built-in sequence of 11,000 PINs, one at a time, until it finds a match or the router locks out.

### Step 4: Confirm authorization
Check the box confirming you own this network or have permission to test it. This attestation is recorded in the audit report.

### Step 5: Start the audit
Tap **Start authorized audit**. The app will temporarily disable framework Wi-Fi, run its own WPS engine on `wlan0`, and test PINs one at a time.

### Step 6: Watch progress
- See which PIN is being tested right now
- View tested/failed/success counts
- If the router locks WPS, the app stops and shows when cooldown expires
- If a PIN succeeds, the exact PIN is shown on screen

### Step 7: Export your report
After the audit, export an HTML or JSON report with:
- Router BSSID/SSID
- Matched PIN (if successful)
- Every PIN attempted and its result
- Lockout events and cooldown times
- Timestamps for everything

The recovered Wi-Fi password is shown on screen only (not saved in reports by default) unless you explicitly opt in to include it.

---

## Safety Features

- **Stops immediately on WPS lockout** — never tries to bypass router protections
- **Per-router cooldown** — if a router locks, you must wait for the cooldown to expire and explicitly approve resuming
- **No background probing** — the app never tests routers without you starting it
- **Persistent progress** — if the app crashes or closes mid-audit, it remembers where it stopped and lets you resume manually
- **No unlimited brute force** — Brute Force mode uses a fixed 11,000-PIN sequence, tested one at a time with lockout protection

---

## What's Tested Successfully

The app has been verified on a rooted Redmi Note 4 (Android 10) against a Realtek RTL8671 router (`Excitel_Prashant_2.4`) using WPS PIN `12345670`, recovering the Wi-Fi passphrase.

---

## Third-Party Components

This app bundles open-source binaries (wpa_supplicant, pixiewps, iw, libnl, OpenSSL) for rooted WPS testing. Each keeps its upstream license. See `THIRD_PARTY_NOTICES.md` for details.

---

*Debug build for authorized self-auditing. Not a signed production release.*