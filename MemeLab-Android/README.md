# MemeLab Android

A native Kotlin Android Studio starter project for Samsung Galaxy A06 and other Android phones.

## Build an APK with GitHub Actions (no Android Studio required)

1. Create a new **public or private** repository on GitHub.
2. Upload the contents of this project folder to the repository (upload the files and folders, not the ZIP file itself).
3. Make sure `.github/workflows/build-apk.yml` is included.
4. Open the repository's **Actions** tab.
5. Select **Build MemeLab APK**, then tap **Run workflow** (or push to the `main` branch).
6. Wait for the workflow to finish successfully.
7. Open the completed workflow run and download the **MemeLab-debug-apk** artifact.
8. Extract that artifact on your phone; it contains `app-debug.apk`. Tap it to install.

GitHub Actions builds the APK in its cloud runner. You do not need Android Studio on your phone.

## Included in this starter build

- Native Android portrait interface
- Import a photo from the Android photo picker
- Finger drawing with a color palette
- Brush size adjustment
- Semi-transparent marker
- Eraser
- Line, rectangle and circle tools
- Add a centered meme caption
- Undo/redo
- Export PNG to `Pictures/MemeLab`

## Build configuration

- Android Gradle Plugin 8.7.3
- Kotlin 2.0.21
- Compile SDK 35
- Minimum SDK 23
- Target SDK 35

## Current limitations

This is an early functional starter, not the complete promised editor yet. It currently supports one background image and centered captions. Independent movable image/text layers, crop/rotate, custom fonts, and richer layer selection are not implemented yet.
