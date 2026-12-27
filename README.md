# Filemi — by Shift and Change Media

**Filemi** (`com.shiftandchangemedia.filemi`) is a power Android File Manager and Cloud Explorer built with **Kotlin & Jetpack Compose (Material 3)**. It combines desktop-grade local file management with deep **Google Drive** integration (shared folders, automated incremental backups, offline cache) and **two ways to share device folders publicly online** (instant Wi-Fi Web Server + 24/7 Google Drive Public Publishing).

## Key Features

### Power Local File Manager
- **Multi-Tab & Dual-Pane Explorer**: Open unlimited tabs, toggle split-screen dual-pane browsing (side-by-side in landscape, stacked in portrait), and copy/move seamlessly across local storage, Google Drive, and network drives.
- **Full Storage & External Drives**: All-Files Storage Access (`MANAGE_EXTERNAL_STORAGE`), SD Card & USB OTG detection, plus Storage Access Framework (SAF) volume mounting.
- **Built-in Archive Manager**: Inspect, extract (with Zip-Slip traversal protection), and compress **ZIP, TAR, TAR.GZ, GZ, and 7z** archives.
- **Storage Analyzer & SHA-256 Duplicate Finder**: Visual breakdown by media category, top largest files, empty folder cleanup, and zero-false-positive exact duplicate removal.
- **Batch Rename Engine**: Prefix/suffix, literal & regex find-and-replace, case transforms, zero-padded sequential numbering, and live conflict preview.
- **Built-in File Viewers**: Pinch-to-zoom Image Viewer, Media3 Audio/Video Player, native PDF Renderer, Monospace Code/Text Editor with save, Archive Browser, and APK Inspector.
- **Safe Recycle Bin (Trash)**: Soft-delete with 1-tap restore to original paths or permanent purge.

### Extended Google Drive Integration
- **1-Tap Native "Continue with Google"**: Uses Android's built-in Google account chooser & Google Play Services `AuthorizationClient` (`com.google.android.gms:play-services-auth`) with silent background token refresh — no Client ID or technical configuration for end users.
- **Full Drive Explorer**: Browse **My Drive**, **Shared with me**, **Shared Drives**, **Starred**, **Recent**, and **Trash** across multiple Google accounts.
- **Zero-Login Public Shared Folder Opener**: Paste any `drive.google.com/drive/folders/...` link to browse and download shared folders immediately — even before signing in.
- **Offline Cache & Sharing Permissions**: Pin Drive files offline, create public viewer links with QR codes, rename, star, upload (resumable chunked uploads), and organize folders.

### Easy Google Drive Backup Engine
- **1-Tap Quick Backup Presets**: Instantly back up **Camera**, **Documents**, **Downloads**, **Screenshots**, or **Music**, or define custom folder backup jobs.
- **Smart Incremental Sync**: Compares file size and modification timestamp so only new or changed files upload, with configurable conflict policies (*Overwrite if newer*, *Skip existing*, *Keep both*).
- **Scheduled Background Backups**: Powered by Android WorkManager (Manual, Every 6h/12h, Daily, Weekly) with Wi-Fi-only and Charging-only constraints, live progress notifications, run logs, and a **Restore Wizard**.

### Share Device Folders for Public View Online
1. **24/7 Public Online Folders (via Google Drive)**: 1-tap **Publish Local Folder Online** mirrors any local folder to `Filemi Public Shares/<folder>` on Google Drive, sets public viewer access, and gives you an instant shareable link + QR code that stays online even when your phone is asleep or offline — with 1-tap **Re-Sync** and **Revoke / Unpublish**.
2. **Instant Built-in Wi-Fi Web Server (LAN)**: Serve any device folder over HTTP/1.1 as a sleek responsive web file explorer with QR code, HTTP Range media streaming, 1-click **Download Folder as ZIP**, optional password protection (HTTP Basic Auth), and optional browser file uploads.

### Network Drives & AES-256 Encrypted Vault
- **Network Drives**: Connect directly to **SMB2/SMB3 (Windows/Mac/NAS LAN)**, **SFTP (SSH)**, **FTP/FTPS**, and **WebDAV** servers.
- **Encrypted File Vault**: Hardware-backed **AndroidKeyStore AES-256-GCM** encryption protected by **BiometricPrompt** (fingerprint/face) and fallback PIN.

## One-Time App Owner Setup (for 1-Tap Google Sign-In)
End users never configure anything — they just tap **Continue with Google** and pick their Google account on their phone. To authorize this signed release build with Google Play Services once:
1. Open [Google Cloud Console](https://console.cloud.google.com/) → **APIs & Services** → enable **Google Drive API**.
2. Configure the **OAuth consent screen** (External) and add scope `https://www.googleapis.com/auth/drive`.
3. Under **Credentials** → **Create Credentials** → **OAuth client ID** → **Android**:
   - **Package name**: `com.shiftandchangemedia.filemi`
   - **SHA-1 certificate fingerprint**: `0F:BD:3A:54:E9:7D:CD:4C:76:8A:EA:07:90:26:68:16:33:84:7A:55`
   *(If publishing on Google Play with Play App Signing, also add the App Signing SHA-1 from Play Console → Setup → App signing.)*

## Deliverables
- **Signed Release APK**: `release/Filemi-v1.2.0.apk`
- **Play Store Bundle (AAB)**: `release/Filemi-v1.2.0.aab`
- **Store Graphics**: `store-assets/app-icon-512x512.png`, `store-assets/feature-graphic-1024x500.png`
- **Privacy Policy**: `PRIVACY_POLICY.md`

## Building & Testing
```bash
gradle testDebugUnitTest
gradle assembleRelease bundleRelease
```
