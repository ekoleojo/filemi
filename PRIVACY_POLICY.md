# Privacy Policy — Filemi

**Effective Date:** December 27, 2026  
**Developer:** Shift and Change Media  
**Application:** Filemi (`com.shiftandchangemedia.filemi`)

## 1. Overview
Filemi is an on-device Android file manager and cloud explorer. Shift and Change Media does **not** operate central tracking servers, does **not** sell user data, and does **not** collect or view your personal files.

## 2. Data Processed On-Device
- **Local Storage & External Media:** Accessed solely on your device when you browse, search, analyze storage, find duplicates, compress/extract archives, back up, or share folders.
- **Encrypted Vault:** Files locked into the Filemi Vault are encrypted locally using AES-256-GCM keys stored in Android KeyStore. Vault PINs are stored only as salted SHA-256 hashes on your device.
- **Network Drives (SMB, SFTP, FTP, WebDAV):** Connection details are stored locally in private app storage and transmitted exclusively to the servers you configure.

## 3. Google Drive Integration & API Services User Data Policy
When you sign in to Google Drive in Filemi:
- Authentication uses OAuth 2.0 directly between your device and Google's servers (`accounts.google.com` and `googleapis.com`).
- Filemi accesses Google Drive solely to perform actions you initiate: listing your Drive and Shared folders, downloading/caching files you open, running scheduled or manual folder backups you configure, and publishing or revoking public folder links you explicitly request.
- Filemi's use and transfer of information received from Google APIs adheres to the [Google API Services User Data Policy](https://developers.google.com/terms/api-services-user-data-policy), including the Limited Use requirements.
- You may disconnect any Google Drive account inside Filemi at any time or revoke access from your Google Account security settings.

## 4. Built-in Wi-Fi Web Server & Public Folder Sharing
- When you start the Wi-Fi Web Server, only the specific folder you select is accessible over your local Wi-Fi network until you stop the server.
- When you publish a folder online via Google Drive, Filemi creates a viewer link ("Anyone with the link") for that specific mirror folder; you can revoke public access at any time from the **Backup & Share** screen.

## 5. Contact
For privacy questions or support, contact Shift and Change Media via the repository issue tracker at `https://github.com/ekoleojo/filemi`.
