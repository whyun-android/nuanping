# 暖屏推广帖：Reddit（r/AndroidTV、r/androidtvbox、r/fdroid、r/opensource）

发帖前先看 [README](README.md) 里要替换的占位内容和通用注意事项。

## 配图

Reddit 发图片帖（Images & Video），按顺序上传：首图 + 4 张英文截图。不允许图片帖的版块，就把首图放进正文。

![Reddit 首图](images/en-hero.png)

| ![Home](../../fastlane/metadata/android/en-US/images/phoneScreenshots/1_home.png) | ![Startup countdown](../../fastlane/metadata/android/en-US/images/phoneScreenshots/2_countdown.png) |
|---|---|
| ![All apps](../../fastlane/metadata/android/en-US/images/phoneScreenshots/3_apps.png) | ![Settings](../../fastlane/metadata/android/en-US/images/phoneScreenshots/4_settings.png) |

## 文案

各版块规则不同，发之前先看置顶帖：有的要求标 `[Dev]`，有的只允许在每周的自我推广帖里发。

**Title**: I made a tiny, open-source Android TV launcher for my parents: big text, no ads, opens their TV app at boot

**Body**:

【My story】e.g. My parents kept getting lost in the ads and recommendations on their TV box's home screen, so I wrote a simpler one.

**NuanPing** is a home screen (launcher) for Android TVs and set-top boxes:

- **Startup app**: after boot it shows a short countdown, then opens the app you picked. Press any key to stay on the home screen. It only does this once per boot, so a crashing app isn't relaunched in a loop.
- **One big "Watch TV" card** on the home screen, plus up to 12 favorites.
- **All apps** in a 6-column grid; hide the ones you don't need.
- **Large text mode**, custom home screen name, optional weather (Open-Meteo).
- Everything works with the remote.

Details:

- Under 100 KB, no third-party libraries.
- Android 4.4+ (API 19), so it runs on old boxes.
- No ads, no tracking, no account. Only the optional weather uses the network.
- GPL-3.0. F-Droid submission in progress.

GitHub: https://github.com/whyun-android/nuanping
Website: 【Website】

Known limitation: some operator-customized boxes don't let you change the default launcher, or reset it after a reboot. If you try it, I'd love to know which device you used.
