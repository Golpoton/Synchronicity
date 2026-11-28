# Synchronicity

**Synchronicity** is an Android backup application written in Kotlin & Jetpack Compose for automatically backing up photos, videos, and arbitrary files from your phone (internal storage and removable SD cards) to a local **SMB/CIFS server** (such as **OpenMediaVault 7**, TrueNAS, Synology, or a Windows/Samba share).

- **Supported UI Languages:** English (default & automatic fallback), Čeština, Deutsch, Español (`Settings → Language` or Android per-app language settings)
- **Minimum Android Version:** Android 13 (API 33) or newer

---

## Screenshots

| Home (Light) | Home (Dark) | Settings Overview | Language Picker |
| :---: | :---: | :---: | :---: |
| ![Home Light](docs/screenshots/home-light.png) | ![Home Dark](docs/screenshots/home-dark.png) | ![Settings Hub](docs/screenshots/settings-hub.png) | ![Language Settings](docs/screenshots/settings-language.png) |

---

## Key Features

- **Safe Incremental Sync:** Tracks synced files locally in Room, writes to `.tmp_<filename>` first, atomically renames on the server, verifies byte size, and handles filename collisions with a safe suffix instead of overwriting.
- **Verified Auto-Cleanup:** Optionally deletes local files older than a configurable number of days — always re-verifying on the SMB server first that the file exists with the exact byte size.
- **Year-Based Media Sorting:** Reads EXIF capture timestamps (`DateTimeOriginal`, `DateTimeDigitized`, `DateTime`) with file modification fallback (`BY_YEAR`, `BY_YEAR_KEEP_SUBFOLDERS`, or `KEEP_STRUCTURE`).
- **Internal Storage & SD Card Support:** Browse and map folders from both internal storage and removable SD cards, plus browse/create folders directly on SMB shares.
- **Home Wi-Fi Binding & LAN Discovery:** Syncs only over Wi-Fi/LAN, can be restricted to a specific Home Wi-Fi SSID, and discovers SMB servers via mDNS (`_smb._tcp.`) + port `445` scanning.
- **Flexible Scheduling:** Periodic background sync (default: every 5 hours via WorkManager) or delayed trigger after new photos/videos (default: +5 minutes).
- **Encrypted Credentials & Material 3 Theme:** SMB passwords are encrypted with **Android Keystore (AES-GCM)**. Supports System, Light, and Dark themes.

---

## 1. For Users — Installing & Using the App

Follow these steps if you just want to install **Synchronicity** on your Android phone without building from source.

### Requirements
- Android **13** or higher
- A local **SMB/CIFS server** (NAS, OpenMediaVault, router share, Windows/Linux shared folder) on the same Wi-Fi network

### Step 1: Download the APK
1. Open the **[Releases](../../releases)** page of this GitHub repository on your phone.
2. Download the latest `.apk` file (for example `Synchronicity-v1.0.0.apk` or `app-release.apk`).

### Step 2: Allow Installation from Unknown Sources
Because the APK is installed outside Google Play, Android will ask you to allow installing apps from your browser or file manager:
1. Tap the downloaded `.apk` file (in your browser's **Downloads** or the **Files** app).
2. When Android shows *"For your security, your phone currently isn't allowed to install unknown apps from this source"*, tap **Settings**.
3. Turn on **Allow from this source** (you can turn it back off after installation if you prefer).
4. Go back and tap **Install** (if Google Play Protect asks to scan the app, allow the scan or choose **Install anyway**).

### Step 3: Grant Initial Permissions & Configure
1. Open **Synchronicity**.
2. Grant the permissions prompted on the home screen / in **Settings → App permissions**:
   - **All files access (`MANAGE_EXTERNAL_STORAGE`):** Required so the app can read your selected folders (including SD cards) and safely delete old verified backups.
   - **Notifications:** Lets the app show background sync progress and summary notifications.
   - **Unrestricted battery usage (recommended):** Prevents Android from killing long photo/video backups while the screen is off.
   - **Location + Always-allow background location (optional):** Only needed if you enable **Home Wi-Fi** SSID restriction (Android requires location permission to read the Wi-Fi SSID in the background).
3. Open **Settings**:
   - **Server (NAS / SMB):** Use automatic LAN discovery or enter your server's IP address, port (`445`), and SMB username/password, then tap **Test**.
   - **Synced folders:** Add one or more source folders from internal storage or SD card and choose the target SMB share/folder and sorting mode.
   - *(Optional)* Adjust **Sync frequency**, **Home Wi-Fi**, **Auto-delete**, **App appearance**, and **Language**.
4. Return to the home screen and tap **Sync now** to run your first backup.

---

## 2. For Developers — Editing & Building from Source

Follow these steps if you want to modify the source code, add features, or build the APK yourself.

### Prerequisites
- **Android Studio** (supporting AGP `9.x` / Gradle `9.x`)
- **JDK 11+** (or Android Studio's embedded JetBrains Runtime)
- **Android SDK** with `compileSdk = 37` (`minSdk = 33`, `targetSdk = 37`)

### Tech Stack
- **Language & UI:** Kotlin, Jetpack Compose, Material 3, Navigation Compose
- **Architecture:** MVVM (`MainViewModel`, `StateFlow`), `SyncEngine`
- **Persistence:** Room (synced file registry), Jetpack DataStore (settings), Android Keystore (AES-GCM password encryption)
- **Background Work:** AndroidX WorkManager (`SyncWorker`, `SyncScheduler`)
- **Networking / SMB:** [SMBJ](https://github.com/hierynomus/smbj) (SMB 2/3), [Rapid7 DCE/RPC](https://github.com/rapid7/dcerpc) (share enumeration), Android `NsdManager` (mDNS)
- **Media:** AndroidX `ExifInterface`

### Project Structure

```text
app/src/main/java/com/golpoton/synchronicity/
├── MainActivity.kt                  # Entry point, permission dialogs & top-level navigation
├── SynchronicityApp.kt              # Application container & notification channel init
├── data/
│   ├── local/                       # Room database, DAO, SettingsRepository, CryptoHelper
│   ├── model/                       # SmbConfig, FolderMapping, SyncSettings
│   └── smb/                         # SmbClientManager & LanServerDiscovery
├── sync/                            # SyncEngine, SyncWorker, SyncScheduler, NetworkMonitor,
│                                    # StoragePathHelper, PhotoMetadataHelper, LocaleHelper, NotificationHelper
└── ui/
    ├── MainViewModel.kt             # Screen state & user actions
    ├── components/                  # Server discovery, SMB browser & folder mapping dialogs
    ├── screens/                     # HomeScreen & SettingsScreen (hub + detail sub-screens)
    └── theme/                       # Color.kt (documented palette) & Theme.kt
```

### Clone & Build Debug APK

```bash
git clone https://github.com/Golpoton/Synchronicity.git
cd Synchronicity
./gradlew :app:assembleDebug
```

- On Windows PowerShell/CMD, use `.\gradlew.bat :app:assembleDebug`.
- Output APK: `app/build/outputs/apk/debug/app-debug.apk`

Install directly via ADB:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Build a Signed Release APK

Release signing credentials are **never committed to Git** (they are listed in [`.gitignore`](.gitignore)).

1. Generate a keystore once (keep the `.jks` file and passwords backed up safely):
   ```bash
   keytool -genkeypair -v \
     -keystore app/release-keystore.jks \
     -storetype PKCS12 \
     -alias synchronicity \
     -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Copy [`keystore.properties.example`](keystore.properties.example) to `keystore.properties` in the project root:
   ```bash
   cp keystore.properties.example keystore.properties
   ```
3. Fill in `storeFile`, `storePassword`, `keyAlias`, and `keyPassword` in `keystore.properties`.
4. Build the release APK:
   ```bash
   ./gradlew :app:assembleRelease
   ```
   Output APK: `app/build/outputs/apk/release/app-release.apk`

### Running Unit Tests

```bash
./gradlew :app:testDebugUnitTest
```

### Versioning

Synchronicity uses standard Android + Semantic Versioning (`MAJOR.MINOR.PATCH`) configured in [`app/build.gradle.kts`](app/build.gradle.kts):
- **`versionName`** (currently `1.0.0`): human-readable version shown in Android App Info and at the bottom of **Settings**.
  - `MAJOR` — breaking changes or major rewrites
  - `MINOR` — new features (backward compatible)
  - `PATCH` — bug fixes and small improvements
- **`versionCode`** (currently `1`): internal integer incremented by `+1` on every release (`1`, `2`, `3`, …) so Android allows updating over an older installed APK.

### Localization (`en`, `cs`, `de`, `es`)
- Default/fallback resources live in [`app/src/main/res/values/strings.xml`](app/src/main/res/values/strings.xml) (`unqualifiedResLocale=en` in [`resources.properties`](app/src/main/res/resources.properties)). Any unsupported system language automatically falls back to **English**.
- Translations live in `values-cs/`, `values-de/`, and `values-es/`.
- To add another language:
  1. Add `app/src/main/res/values-<lang>/strings.xml`.
  2. Register the language code in `androidResources.localeFilters` in [`app/build.gradle.kts`](app/build.gradle.kts), [`AppLanguage`](app/src/main/java/com/golpoton/synchronicity/data/model/SyncSettings.kt), [`LocaleHelper.kt`](app/src/main/java/com/golpoton/synchronicity/sync/LocaleHelper.kt), and [`SettingsScreen.kt`](app/src/main/java/com/golpoton/synchronicity/ui/screens/SettingsScreen.kt).

---

## OpenMediaVault 7 (Dual-Disk Mirroring) Tip

1. Enable **Services → SMB/CIFS** in OpenMediaVault 7 (SMB 2/3 works out of the box) and create your shared folder (e.g., `Photos`).
2. **Dual-drive protection:** Instead of uploading every photo twice over Wi-Fi from your phone, mirror the share directly on the server using **OMV → System → Scheduled Tasks** with `rsync`:
   ```bash
   rsync -av --ignore-existing /srv/dev-disk-by-uuid-PRIMARY/Photos/ /srv/dev-disk-by-uuid-BACKUP/Photos/
   ```

---

## Google Play Note (`MANAGE_EXTERNAL_STORAGE` & Battery Exemption)

> **Important:** Synchronicity requests `MANAGE_EXTERNAL_STORAGE` (*All files access*) and `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (*Unrestricted battery usage*) so it can read user-selected directories (including `DCIM/Camera` and SD cards), keep long-running backups alive while the screen is off, and silently clean up verified old backups without per-file system confirmation popups.
>
> This is ideal for personal sideloading and GitHub Releases. If you plan to distribute the app publicly on **Google Play**, you will need to migrate file access/deletion to **Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`)** or `MediaStore.createDeleteRequest()`, and justify or replace `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, as Google Play restricts both permissions.
