# NuanPing

[中文说明](README.zh-CN.md)

NuanPing ("warm screen" in Chinese) is a simple home screen (launcher) for Android TVs and set-top boxes. It is made for family TVs: big text, few choices, and everything works with a TV remote.

![Home screen](fastlane/metadata/android/en-US/images/phoneScreenshots/1_home.png)

- Package: `com.whyun.nuanping`
- Android 4.4 (API 19) or newer
- No third-party libraries, no ads, no tracking
- License: GPL-3.0-or-later (see [LICENSE](LICENSE))

## Features

- **Startup app**: after boot, shows a countdown (3 seconds by default) and then opens the app you chose. Press any key to cancel. It opens the app only once per boot, so a crashing app is not relaunched in a loop.
- **Watch TV card**: the biggest card on the home screen. Press OK to open the startup app. Long-press OK to choose another app.
- **Favorites**: up to 12 apps. Long-press OK on a card to move it left or right, remove it, or set it as the startup app. Apps with a TV banner show their banner.
- **All apps**: a 6-column grid. Long-press OK (or press Menu) to add to favorites, set as the startup app, hide, or open app info.
- **Clock, date, network status, weather**: weather comes from [Open-Meteo](https://open-meteo.com/) and is shown after you pick a city in Settings.
- **Settings**: startup app, open at boot, countdown (0/3/5/10 s), open every time Home is pressed, wallpaper, large text, language, weather, local network control, hidden apps, change default home app, open another home app, system settings.
- **Local network control** (off by default): when turned on, agents, scripts or phones on the same local network can change settings and open apps through an HTTP API. Each device must first pair with a code shown on the TV screen. See [docs/agent-api.md](docs/agent-api.md) (in Chinese).

## Privacy

Network access is used only for the optional weather. When you search for a city, the city name is sent to Open-Meteo. To get the weather, only the city's coordinates are sent. On old devices where HTTPS fails, these requests fall back to plain HTTP (allowed only for the two Open-Meteo hosts in `res/xml/network_security_config.xml`).

When local network control is turned on, NuanPing listens on port 7676 on the local network. It accepts requests only from private addresses and paired devices, and still sends nothing out on its own.

## Build

Requires JDK 17.

```
./gradlew assembleRelease
```

The APK is in `app/build/outputs/apk/release/`. The release build is signed only when `nuanping.jks` is found in `keystore/` or `../keystore/` and a password is given (the `NP_KS_PASS` environment variable, or `nuanping.properties` with one line `password=...` next to the keystore). Otherwise the APK is unsigned. The keystore is never committed.

## Install and set as the default home app

```
adb install -r app-release.apk
```

```
adb shell cmd package set-home-activity com.whyun.nuanping/.HomeActivity
```

Without adb: press Home on the remote and choose NuanPing, then "Always".

To go back to the previous home app, use Settings → "Change default home app", or uninstall:

```
adb uninstall com.whyun.nuanping
```

## Known limitations

- Some operator-customized boxes do not allow changing the default home app, or reset it after a reboot.
- Wallpapers are built-in colors only.

## Translations

English is the default (`values/strings.xml`). Simplified Chinese is in `values-zh/strings.xml`. Store texts are in `fastlane/metadata/android/`.
