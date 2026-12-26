<p align="center"><img src="docs/luma.svg" width="104" alt="Luma snowflake"></p>
<h1 align="center">Luma · 浮光</h1>
<p align="center">A floating radial launcher for Android phones and tablets.</p>
<p align="center"><a href="README.md">English</a> · <a href="docs/README.zh-CN.md">简体中文</a> · <a href="docs/README.ja.md">日本語</a></p>
<p align="center">
  <a href="https://github.com/yukitoketekita/Luma/actions/workflows/build.yml"><img alt="Build" src="https://github.com/yukitoketekita/Luma/actions/workflows/build.yml/badge.svg"></a>
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-427FA8">
  <a href="LICENSE"><img alt="MIT" src="https://img.shields.io/badge/license-MIT-589BC3"></a>
</p>

Slide from the snowflake toward an app and lift your finger to open it. Slide back to cancel. Luma arranges up to six shortcuts around the button and folds them into an arc near an edge or corner.

## 1.0.3-actions · Preview

[**Luma-1.0.3-actions.apk**](downloads/Luma-1.0.3-actions.apk)

In Menu, use the arrows to reorder system actions and the minus button to remove one. Add brings removed actions back and offers optional Lock. Your order is shared by the direct and lightning menus. Restore defaults returns to the original six actions.

[Branch builds](https://github.com/yukitoketekita/Luma/actions/workflows/build.yml?query=branch%3Aui%2Fadaptive-settings-101) · Download Luma-debug from a successful run. This preview uses a separate package. Its debug signing key can vary between runs.

Use Menu to choose actions, apps or both. Hold the lightning bolt for 0.4 seconds, slide to a command and release. Return to the snowflake to cancel. This build fixes the notification title when Android supplies a literal label.

## Luma 1.0.1

[Download signed APK](https://github.com/yukitoketekita/Luma/raw/main/downloads/Luma-1.0.1.apk)

A tap or long press spins the snowflake once. With the screenshot action, the snowflake reappears and spins after capture. When selection ends, the snowflake finishes its current turn. A single tap assigned to Back waits 150 ms, or runs immediately if double-tap is disabled. Choose clockwise, counterclockwise or off under **Style**.

The stable app ID is `io.github.yukitoketekita.luma.stable`. It can coexist with 0.10 and 0.11 Preview. Pause the old button and configure the new installation separately. The Actions debug build uses a different signing key and cannot update a signed release.

## Install

Open [Build Luma](https://github.com/yukitoketekita/Luma/actions/workflows/build.yml), select a successful run, and download **Luma-debug** under Artifacts while signed in. Extract the ZIP and install the APK. These are test builds. A different signing key prevents an in-place update. Uninstalling clears your settings.

## Set up

1. Open **Apps** and search by name or package to assign up to six shortcuts.
2. Open **Overview**, select **Accessibility**, and enable Luma in Android settings.
3. Choose a shape, color, size and idle opacity under **Style**. The blur option requires Android 12 or later and system support. When unavailable, the background stays clear.

| Gesture | Default action |
| --- | --- |
| Tap | Open the menu |
| Double tap | Show recent apps |
| Hold for 500 ms | Take a system screenshot |
| Swipe and release | Launch the highlighted shortcut |
| Double tap and drag | Move the button anywhere |

Remap the first four actions in **Gestures**. Luma remembers portrait and landscape positions separately. Per-app window sizing is experimental and may be ignored by Android.

## Compact drawer · 0.10.0

The drawer opens near your finger and shows up to five icons per row. Tap outside to close it. Under **Apps → Drawer actions**, choose how to launch an app.

| Mode | Gesture |
| --- | --- |
| Release to launch | Slide to an icon and lift your finger, or tap it. |
| Hold for window mode (default) | Hold over an app for 0.4 seconds, then slide to blue for a floating window or purple for full screen and release. |
| Hold to launch | Stay on an icon for 0.55 seconds to launch without lifting your finger. |

## What's new in 0.9.0

- **App drawer** · Choose apps under **Apps**. Hover over the drawer icon for 0.4 seconds, slide to an app, then release to launch. Hover over an app in the radial menu to choose a window mode.
- **Background operation** · Open **Overview** to enable the optional foreground notification, restore it after reboot, check battery settings or hide the settings card from Recents.
- **Optional Shizuku integration** · Start Shizuku (API 13+) and authorize Luma under **Overview → Background operation**. Check Luma’s background access and standby bucket. Only when restricted, you can confirm a change to Luma’s own `RUN_ANY_IN_BACKGROUND` setting. Luma reads the result back. Revoking Shizuku access does not undo a change. Use Android app settings to restrict background use again.

The launcher works without Shizuku. The [Shizuku SDK license](app/src/main/assets/LICENSE-Shizuku.txt) is included in the APK.

## Privacy

The accessibility service draws the overlay and performs user-selected actions. It does not request window contents. Luma queries launchable apps for the picker, stores preferences locally, and requests no Internet permission. Disable the service in Android settings to revoke access.

## Build and test

Use JDK 17, Android SDK 35 and Gradle 8.11.1. The debug APK is written to `app/build/outputs/apk/debug/`.

```sh
gradle :app:assembleDebug
```

With Kotlin CLI 2.1.20, run the gesture and layout checks from the project root.

```sh
kotlinc app/src/main/java/io/github/yukitoketekita/luma/Motion.kt tests/Check.kt -include-runtime -d /tmp/luma-tests.jar
java -jar /tmp/luma-tests.jar
```

## Contributing

Please include your Android version, device model, screen orientation and steps to reproduce when reporting a problem.

## License

[MIT](LICENSE) · [Luma source notice](docs/LICENSE-source) · Snowflake adapted from [coolicons](https://github.com/krystonschwarze/coolicons) by Kryston Schwarze under the [MIT license](LICENSE-coolicons).
