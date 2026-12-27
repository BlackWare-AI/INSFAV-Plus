# INSFAV Plus

<img src="web/static/logo.jpg" alt="INSFAV Plus" width="112">

[Download the latest APK](https://github.com/BlackWare-AI/INSFAV-Plus/releases/latest)

An Android app for browsing and managing Instagram Favorites collections imported from compatible InstaPro JSON backups. It does not sync with Instagram. [INSFAV](https://github.com/BlackWare-AI/INSFAV) is a separate app with independent data and sessions.

## Features

- Import, browse, and search Favorites collections.
- View local WebP thumbnails and online HD profile photos.
- Mark accounts as favorites and optionally archive original HD photos with version history.
- Optional Thumbnail Fetcher with queued downloads, resume, and retries.
- Export Favorites data and create a separate encrypted settings/session backup.

## Quick start

<details>
<summary>Show setup and usage</summary>

1. Install the latest signed APK.
2. Import a JSON backup from a compatible **SamMods InstaPro 15.30 or earlier** version.
3. To view local thumbnails, select your `.thumbnails` folder using Android's folder picker.
4. For online HD viewing, open **Settings → Thumbnail Fetcher → Instagram** and sign in. Complete any security checks yourself.
5. For bulk downloads, grant access to the destination folder, then choose **Start Missing** or **Resume**.

Opening the app does not automatically start a bulk download.

</details>

## Favorites archive and privacy

<details>
<summary>Show details</summary>

Add accounts from the HD Viewer or by long-pressing an avatar in grid view. Favorite usernames are included in Favorites JSON export/import.

An original HD image is archived when the HD Viewer is opened manually or an avatar long-press starts an HD download; the archive is stored in `.thumbnails/HDarchive`. Changed photos are kept as separate versions; identical images are not duplicated. Removing an account from Favorites does not delete its archived images. Archive images are separate from the Favorites JSON file.

Instagram sessions are handled in the app's WebView. Saved cookie copies are encrypted locally and are not included in diagnostics or shared with other apps. Expired or server-revoked sessions cannot be restored by the app.

Thumbnail Fetcher can be disabled independently; HD viewing and thumbnail conversion remain available.

</details>

## Build from source

<details>
<summary>Show requirements and commands</summary>

Requirements: JDK 17, Android SDK 35 / Build Tools 35.0.0, and Node.js.

```sh
npm ci
npm run web
npm test
./gradlew :app:testDebugUnitTest :app:lintDebug
```

Package: `com.instagram.insfav.plus`. Release APKs are built by the signed GitHub Actions workflow.

</details>

## Links

- [App update and recovery guide](docs/app-updates.md)
- [Releases](https://github.com/BlackWare-AI/INSFAV-Plus/releases)
- [INSFAV project](https://github.com/BlackWare-AI/INSFAV)
