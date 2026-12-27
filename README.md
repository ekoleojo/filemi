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
- **Multi-Account OAuth 2.0 (PKCE + Device Code)**: Browse **My Drive**, **Shared with me**, **Shared Drives**, **Starred**, **Recent**, and **Trash** across multiple Google accounts.
- **Public Shared Folder Opener**: Paste any `drive.google.com/drive/folders/...` URL to browse and download shared folders immediately.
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

## Google Drive OAuth Setup
1. Open [Google Cloud Console](https://console.cloud.google.com/) → **APIs & Services** → enable **Google Drive API**.
2. Under **Credentials**, create an OAuth 2.0 Client ID (Android or Desktop/TV client) and authorize redirect URI:
   `com.shiftandchangemedia.filemi:/oauth2redirect`
3. In Filemi → **Drive** → tap **Connect Google Drive**, enter your Client ID, and sign in via Browser (PKCE) or Device Code.
4. Optional build-time defaults: export `FILEMI_GDRIVE_CLIENT_ID` and `FILEMI_GDRIVE_API_KEY` before running Gradle.

## Deliverables
- **Signed/Release APK**: `release/Filemi-v1.0.0.apk`
- **Play Store Bundle (AAB)**: `release/Filemi-v1.0.0.aab`
- **Store Graphics**: `store-assets/app-icon-512x512.png`, `store-assets/feature-graphic-1024x500.png`
- **Privacy Policy**: `PRIVACY_POLICY.md`

## Building & Testing
```bash
gradle testDebugUnitTest
gradle assembleRelease bundleRelease
```
