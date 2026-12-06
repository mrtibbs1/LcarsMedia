# LCARS Media — Windows + Android

A media player with a Picard-era LCARS interface. It plays **music, podcasts, audiobooks and video**, and it lets you
build **audio and video playlists** and move them, with their media files, between the Windows app and the
Android app **over Wi-Fi or a USB cable**.

One Kotlin codebase (Compose Multiplatform) builds both apps. The LCARS UI, playlists, podcasts and transfer engine are
shared. Only playback, file access and device discovery are written per platform.

| | Android | Windows |
|---|---|---|
| Playback | Media3 ExoPlayer, background playback, lock-screen controls | VLC (vlcj); video is drawn inside the LCARS frame |
| Library | MediaStore (music / podcasts / audiobooks / video) | Folders you choose (Music, Videos, Podcasts, Audiobooks by default) |
| Podcasts | RSS subscribe, stream or download | same |
| Audiobooks / podcasts | resume point, ±30 s, 0.8×–2× speed | same |
| Wi-Fi link | Android NSD (DNS-SD) | JmDNS (DNS-SD) |
| USB link | phone side runs the sync server | `adb forward` to the phone |

---

## Get the Windows .exe and Android APK (no tools on your PC)

1. Create a new repository on GitHub and upload this folder (or `git push` it).
2. Open the **Actions** tab. The **Build LCARS Media** workflow runs automatically (about 10 minutes).
3. Open the finished run and download:
   * **LCARSMedia-Windows**: `LCARSMedia-1.0.0.exe` (installer), `.msi`, and `LCARSMedia-portable-windows.zip`
     (unzip and run `LCARSMedia.exe`, no install needed)
   * **LCARSMedia-Android**: `LCARSMedia-android.apk` (copy it to the phone and open it; allow "install unknown apps")

To publish a release with the files attached, push a tag: `git tag v1.0.0 && git push --tags`.

## Or build on your own PC

You need **JDK 17 or newer**. Android Studio's bundled JDK works.

```bat
gradlew.bat :composeApp:run              :: run the Windows app directly
gradlew.bat :composeApp:packageExe       :: installer -> composeApp\build\compose\binaries\main\exe\
gradlew.bat :composeApp:createDistributable :: portable folder with LCARSMedia.exe
gradlew.bat :composeApp:assembleRelease  :: Android APK -> composeApp\build\outputs\apk\release\
```

Or open the folder in **Android Studio** (with the Kotlin Multiplatform plugin) and run the `composeApp` Android target.

## What the Windows app needs at runtime

* **VLC media player 3.x, 64-bit**: https://www.videolan.org/ (LCARS Media uses VLC's codecs, so every common format plays).
* **For USB transfer only:** Android **platform-tools** (adb):
  https://developer.android.com/tools/releases/platform-tools. Put it on your PATH, or unzip the `platform-tools` folder
  next to `LCARSMedia.exe`. If Android Studio is installed, its copy is found automatically.
* The first time it runs, Windows Firewall asks whether to allow network access. Allow **Private networks** so the
  phone can reach the PC over Wi-Fi.

---

## Using it

**Library** has Music, Podcasts, Audiobooks and Video tabs, plus search. Tap a record to play it, or press **+** to add it
to a playlist. On Windows, **Folders** chooses which folders are scanned. Anything under a folder whose name contains
"podcast" is filed as a podcast, "audiobook" (or an `.m4b` file) as an audiobook, and video files as video.
Podcasts › **Feeds**: paste an RSS URL, then **Stream** or **Get** (download) episodes.

**Playlists**: **New audio** or **New video**, then add from the Library. Reorder with Up/Dn, remove with Del,
and use Play, Shuffle or Rename.

**Now Playing**: big LCARS display, seek bar, Prev / Play / Next. Podcasts and audiobooks get ±30 s and speed buttons and
reopen where you stopped. Video gets ±10 s.

**Transfer**
1. Open LCARS Media on both devices.
2. Link them:
   * **Wi-Fi:** both on the same network. The other device appears under *Devices on this network*; press **Link**.
     If it doesn't appear (some routers block discovery), type the address shown under *This device* on the other app.
   * **USB (from the PC):** on the phone turn on *Developer options › USB debugging*, plug in the cable, and press
     **Connect Android via USB** in the Windows app. Accept the prompt on the phone. The phone app opens by itself.
3. Choose **Copy media files** (sends only the files the other side is missing) or **Playlist only**.
4. **Receive** pulls a playlist from the other device; **Send** pushes one of yours.

Where received files go:
* Windows: `%USERPROFILE%\LCARS Media\<MUSIC|PODCAST|AUDIOBOOK|VIDEO>`
* Android: `Android/data/com.lcars.media/files/LCARS/<kind>` (deleted if the app is uninstalled)

Playlists match files by **file name + size**, so a playlist made on one device plays on the other once the files are
there, even if they sit in different folders.

---

## Project layout

```
composeApp/src/
  commonMain/   shared: models, playlists, podcasts (RSS), resume points,
                sync protocol (Ktor server + client), LCARS UI (theme, elbows, pills, screens)
  androidMain/  ExoPlayer + MediaSessionService, MediaStore scan, NSD discovery
  desktopMain/  VLC player with in-frame video, folder scan, JmDNS discovery, adb USB bridge
.github/workflows/build.yml   builds EXE/MSI/portable ZIP on Windows and the APK on Linux
```

Sync protocol (port 47810, plain HTTP + JSON) is documented at the top of `sync/SyncProtocol.kt`.

## Customising the look

* Colours: `ui/theme/LcarsTheme.kt` (`Lcars` object).
* Font: LCARS uses a tall condensed face. For the authentic look, add **Antonio** (free, Google Fonts) as a Compose
  resource (`composeApp/src/commonMain/composeResources/font/antonio.ttf`) and point `LcarsFont` at it. Until then the
  system sans-serif is narrowed slightly.

## Notes and limits

* The Android release APK is signed with the debug key so it installs straight from CI. Set up your own signing key
  before publishing to the Play Store.
* Transfers use plain HTTP on your local network or USB cable. Don't expose port 47810 to the internet.
* The phone app must be open, or playing in the background, during a transfer.
