# Xcas Pad (Revived)

### A Computer Algebra System for Android — brought back to life

This is a **maintained fork** of the original [Xcas Pad](https://github.com/xcaspad/android_xcaspad) app by Leonel Hernández Sandoval, which was last updated around 2018 and had accumulated numerous crashes and compatibility issues on modern Android devices.

This fork picks up where the original left off: fixing critical bugs, restoring removed features, and upgrading the app to run on current Android versions (up to Android 16 / API 36).

## What's new in this fork

- **Android 16 support** — upgraded to compileSdk/targetSdk 36, AGP 8.7.3, Gradle 8.10.2
- **Function plotting restored** — `plot(sin(x))`, `plot(x^2, x, -3, 3)` etc. render actual graphs again (was disabled in the original)
- **Interactive 3D plotting** — `plot3d(...)` surfaces can be rotated by dragging and zoomed by pinching
- **Critical crash fixes** — JNI memory leaks, null pointer exceptions, ClassNotFoundException on Material Components, stale RecyclerView positions
- **Session persistence** — save and restore calculator sessions
- **LaTeX export & Markdown sharing**
- **Haptic feedback** on operations
- **v1.20.0** — ordered history/bookmarks persistence (no more scrambled order after restart), storage permissions removed, session search covers outputs & is case-insensitive, deprecated AsyncTask/ProgressDialog replaced, operation list refactored for testability (26 unit tests green)
- **v1.21.0** — **German language support**: full German UI (values-de, also selectable per app in Android 13+ system settings), every hard-coded English string moved into resources, "Deutsch" added to the help-language picker, and all 1347 help entries translated into German (fallback to English for entries without a German text)
- **v1.22.0** — bugfix batch: stable drag-reorder (no double notify), session restore on normal relaunch (incl. output bitmaps, 8 MB cap, v1→v2 prefs migration), lossless .cas format (`in> `/`ans> ` tags, UTF-8), help related-navigation fixed (sorted dataset, language-keyed cache, per-line parse isolation), update-checker hardening (receiver cleanup, HTTPS-only, prerelease-aware version compare, unknown-apps permission flow), lifecycle/null-safety guards, last-resort dark-mode colors, German zoom hint corrected (42 unit tests)
- **v1.22.1** — edge-to-edge fix for targetSdk 36 (Help, Help detail and Settings content no longer slide under the ActionBar) and settings history-size heading no longer shows the raw %1$d placeholder

## Features

- Full Giac/Xcas CAS engine (same kernel as the HP Prime calculator)
- 2D pretty-printed math output rendered as images
- Function plotting with axes and grid
- Symbolic computation: simplify, factor, solve, integrate, differentiate, limits, series
- Numeric computation: matrices, linear algebra, statistics
- Programming: loops, functions, sequences
- Autocomplete for 400+ CAS commands
- Session history with bookmarks

## Screenshots

| Calculator | Plot |
|---|---|
| Pretty-printed CAS output | Function graphs with axes |

## Requirements

- Android 4.0.3+ (minSdk 15)
- ARM (armeabi, armeabi-v7a)

## Building from source

### Prerequisites

- Android Studio (latest)
- Android SDK with API 36
- Java 17

### Build the APK

```console
git clone https://github.com/hendr15k/android_xcaspad.git
cd android_xcaspad
./gradlew assembleRelease
```

The pre-built native library (`libxcaspad.so`) is included in `libs/`, so no NDK is required for a standard build.

### Rebuilding the native library (optional)

Only needed if you modify the JNI/C++ code:

1. Download Android NDK r10e
2. Download Giac source (1.4.9+) and place it alongside this project
3. Run `ndk-build` from the `jni/` directory

See the [original build instructions](https://github.com/xcaspad/android_xcaspad) for details.

## Credits

- **Bernard Parisse** — [Giac/Xcas](https://www-fourier.ujf-grenoble.fr/~parisse/giac.html) CAS engine
- **Leonel Hernández Sandoval** — original Xcas Pad Android app
- This fork — bug fixes, feature restoration, modern Android support

## License

GPL v3
