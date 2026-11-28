# Mi-Gal

Android TV gallery for photos, GIFs, and videos. No crop, filters, or drawing. Offline. You build it in Android Studio and sideload it. This folder is the project, not a finished APK.

## Open it

1. Unzip this download.
2. Install Android Studio Ladybug (2024.2) or newer. Newer Studio builds pass `--jvm-vendor` to Gradle, which needs Gradle 8.10 or later. This project uses 8.14.8. The JDK that comes with Studio is the right one (17).
3. **File → Open** and choose the `Mi-Gal` folder. That folder contains `settings.gradle.kts`. Do not open the zip itself.
4. Let Gradle sync. The first sync downloads Gradle 8.14.8 and, if you don't have it yet, Android SDK 35. Accept the SDK install prompt if Studio shows one.
5. Pick a device: an Android TV emulator (API 33 or newer) or a TV box with USB debugging turned on.
6. Press Run.

## First launch

Mi-Gal asks for **All files access**. That is how it reads and deletes files on internal storage, an SD card, and USB. Choose **Allow**, then turn access on in the system screen that opens. Until you do, the grid stays locked.

On a TV remote: D-pad moves, Center selects, Back goes up a level.

## What it does

- Home grid is 3 thumbnails across, with 4 rows on screen. Picture folders are first. Videos are last, not mixed into the photos.
- Sidebar is icons only: Settings, Favorites, Trash, Folders. Press the active one again to return to Photos.
- Settings slides in over the right third of the screen.
- Open a photo, GIF, or video for a full-screen view. A black glass bar fades in and out with delete, favorite, share, and info. Videos add play/pause and a seek bar. GIFs play on their own.
- Delete moves the file into a hidden `.MiGalTrash` folder on that same volume. Restore puts it back. **Delete forever** (and Empty trash) really removes it from internal storage, SD, or USB.
- Copy, move, and new folders go onto an SD card.
- Share hands the file to another app on the device.
- Face grouping runs on the device, preferably while it is charging, and builds rough albums named Person 1, Person 2, and so on. It is not name recognition and nothing is uploaded. Leave the device charging overnight if you want those albums filled in.

## If sync fails

- Use JDK 17 (File → Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK).
- Install Android SDK Platform 35 from the SDK Manager.
- Run again. The first sync needs a network connection so Gradle can download the build tools. The app itself does not use the network.

## Play Store

`MANAGE_EXTERNAL_STORAGE` is restricted on Google Play. This project is meant to be sideloaded, the same way a private TV app is installed.
