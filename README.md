# Synchronicity

**Synchronicity** is an Android backup application written in Kotlin & Jetpack Compose for automatically backing up photos, videos, and arbitrary files from your phone (internal storage and removable SD cards) to a local **SMB/CIFS server** (such as **OpenMediaVault 7**, TrueNAS, Synology, or a Windows/Samba share).

> **UI Language:** The in-app user interface is currently in **Czech** (`strings.xml`), while the codebase and documentation include English comments for easy maintenance and customization.

---

## Features

- **Safe Incremental Sync**
  - Uploads only new or modified files (tracked locally in Room and verified against the SMB server).
  - Writes to a temporary `.tmp_<filename>` first, atomically renames it to the final name, and verifies the file size on the server before marking it synced.
  - Handles filename collisions safely: if a different file with the same name already exists on the server, it saves the new file with a collision-safe suffix instead of overwriting.
- **Verified Auto-Cleanup (Never Deletes Unbacked Files)**
  - Optionally deletes local files older than a configurable number of days (`deleteOlderThanDays`).
  - **Double-check guarantee:** Before deleting any local file, the app re-verifies directly on the SMB server that the target file still exists and has an identical byte size.
- **Year-Based Media Sorting**
  - Reads EXIF capture timestamps (`DateTimeOriginal`, `DateTimeDigitized`, `DateTime`) with file modification fallback and organizes files into year subfolders (e.g., `2026/IMG_1234.jpg`).
  - Supports three sorting modes per folder mapping:
    - `BY_YEAR` (`2026/IMG_1234.jpg`)
    - `BY_YEAR_KEEP_SUBFOLDERS` (`2026/Trips/IMG_1234.jpg`)
    - `KEEP_STRUCTURE` (mirrors the phone folder tree)
- **Internal Storage & SD Card Support**
  - Browse and map folders from both internal storage and removable SD cards, plus browse/create folders directly on SMB shares (multi-disk / multi-share setups supported).
- **Home Wi-Fi Binding & LAN Discovery**
  - Runs only over Wi-Fi/LAN and can be restricted to a specific Home Wi-Fi SSID.
  - Discovers SMB servers automatically using mDNS (`_smb._tcp.`) + parallel TCP port `445` subnet scanning, or accepts manual IP/port entry.
- **Flexible Scheduling**
  - Periodic background sync (default: every 5 hours via WorkManager).
  - Delayed media-change trigger (`MediaStore` content URI trigger with a default 5-minute delay, preventing accidental upload of quick test shots deleted shortly after capture).
- **Encrypted Credentials & Customizable Theme**
  - SMB passwords are encrypted at rest with **Android Keystore (AES-GCM)**.
  - Material 3 Light & Dark themes — all color tokens are centrally documented in [`Color.kt`](app/src/main/java/com/example/synchronicity/ui/theme/Color.kt).

---

## Tech Stack

- **Language & UI:** Kotlin, Jetpack Compose, Material 3, Navigation Compose
- **Architecture:** MVVM (`MainViewModel`, `StateFlow`), `SyncEngine`
- **Persistence:** Room (synced file registry), Jetpack DataStore (settings), Android Keystore (AES-GCM password encryption)
- **Background Work:** AndroidX WorkManager (`SyncWorker`, `SyncScheduler`)
- **Networking / SMB:** [SMBJ](https://github.com/hierynomus/smbj) (SMB 2/3), [Rapid7 DCE/RPC](https://github.com/rapid7/dcerpc) (share enumeration), Android `NsdManager` (mDNS)
- **Media:** AndroidX `ExifInterface`
- **Min SDK / Target SDK:** Android 13 (API 33) / Android 17 (API 37)

---

## Project Structure

```text
app/src/main/java/com/example/synchronicity/
├── MainActivity.kt                  # Entry point, permission dialogs & top-level navigation
├── SynchronicityApp.kt              # Application container & notification channel init
├── data/
│   ├── local/                       # Room database, DAO, SettingsRepository, CryptoHelper
│   ├── model/                       # SmbConfig, FolderMapping, SyncSettings
│   └── smb/                         # SmbClientManager & LanServerDiscovery
├── sync/                            # SyncEngine, SyncWorker, SyncScheduler, NetworkMonitor,
│                                    # StoragePathHelper, PhotoMetadataHelper, NotificationHelper
└── ui/
    ├── MainViewModel.kt             # Screen state & user actions
    ├── components/                  # Server discovery, SMB browser & folder mapping dialogs
    ├── screens/                     # HomeScreen & SettingsScreen (hub + detail sub-screens)
    └── theme/                       # Color.kt (documented palette) & Theme.kt
```

---

## OpenMediaVault 7 (Dual-Disk Mirroring) Recommendation

1. Enable **Services → SMB/CIFS** in OpenMediaVault 7 (SMB 2/3 works out of the box) and create your shared folder (e.g., `Photos`).
2. **Dual-drive protection:** Instead of uploading every photo twice over Wi-Fi from your phone, mirror the share directly on the server using **OMV → System → Scheduled Tasks** with `rsync`:
   ```bash
   rsync -av --ignore-existing /srv/dev-disk-by-uuid-PRIMARY/Photos/ /srv/dev-disk-by-uuid-BACKUP/Photos/
   ```

---

## Building & Release Signing

### 1. Debug Build
Open the project in Android Studio or run:
```bash
./gradlew :app:assembleDebug
```

### 2. Signed Release APK (Installable on Any Android Phone)
Release signing credentials are **never committed to Git**. To build a signed release APK:

1. Generate your keystore (only once — keep the `.jks` file and passwords in a safe backup!):
   ```bash
   keytool -genkeypair -v \
     -keystore app/release-keystore.jks \
     -storetype PKCS12 \
     -alias synchronicity \
     -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Copy the template file [`keystore.properties.example`](keystore.properties.example) to `keystore.properties` in the project root:
   ```bash
   cp keystore.properties.example keystore.properties
   ```
3. Fill in `storePassword`, `keyAlias`, and `keyPassword` in `keystore.properties`.
4. Build the signed release APK:
   ```bash
   ./gradlew :app:assembleRelease
   ```
   Output APK: `app/build/outputs/apk/release/app-release.apk`

5. **Install on your phone:**
   - Copy `app-release.apk` to your phone and tap it to install (allow *"Install unknown apps"* when prompted), **or**
   - Install via ADB:
     ```bash
     adb install -r app/build/outputs/apk/release/app-release.apk
     ```

### 3. Running Unit Tests
```bash
./gradlew :app:testDebugUnitTest
```

---

## Git & Publishing Checklist (Private → Public)

Before pushing or switching a private repository to public, verify:
- `keystore.properties`, `*.jks`, `*.keystore`, `local.properties`, and `*.apk` remain ignored in [`.gitignore`](.gitignore) (never commit signing keys or passwords).
- No personal IP addresses, Wi-Fi SSIDs, or server usernames are hardcoded in source files or screenshots.
- Add an open-source `LICENSE` file (e.g., MIT or Apache-2.0) before making the repository public.

---

## Google Play Note (`MANAGE_EXTERNAL_STORAGE` & Battery Exemption)

> **Important:** Synchronicity currently requests `MANAGE_EXTERNAL_STORAGE` (*All files access*) and `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (*Unrestricted battery usage*) so it can read user-selected directories (including `DCIM/Camera` and SD cards), keep long-running backups alive while the screen is off, and silently clean up verified old backups without per-file system confirmation popups.
>
> This is ideal for personal sideloading and private use. If you plan to distribute the app publicly on **Google Play**, you will need to migrate file access/deletion to **Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`)** or `MediaStore.createDeleteRequest()`, and justify/replace `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, as Google Play restricts both permissions.
