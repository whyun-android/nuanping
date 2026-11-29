# 暖屏（NuanPing）

[English](README.md)

给家里电视和机顶盒用的简洁桌面（HOME 应用）。字大、选项少，所有操作都能用遥控器完成。

![首页](fastlane/metadata/android/zh-CN/images/phoneScreenshots/1_home.png)

- 包名：`com.whyun.nuanping`
- 支持 Android 4.4（API 19）及以上
- 不使用第三方库，没有广告和跟踪
- 许可证：GPL-3.0-or-later（见 [LICENSE](LICENSE)）

## 功能

- **开机应用**：开机后倒计时（默认 3 秒）自动打开你选择的应用，按任意键取消。每次开机只自动打开一次，应用崩溃时不会被反复拉起。**开机应用默认未设置**，首次使用时在首页按确定键选择。
- **看电视**：首页最大的卡片，按确定键打开开机应用；长按确定键可以更换。
- **常用**：最多 12 个。用“添加常用”添加；在卡片上长按确定键可以左右移动、移除、设为开机应用。应用有电视横幅图时显示横幅图，底部加上应用名。
- **全部应用**：6 列宫格。长按确定键（或按菜单键）可以加到常用、设为开机应用、隐藏、查看应用信息。
- **时间、日期、网络状态、天气**：天气来自 Open-Meteo（免费、无需 key），在设置里搜索并选择城市后显示。
- **设置**：开机应用、开机自动进入、倒计时（0/3/5/10 秒）、每次回桌面都进入、壁纸（5 种）、大字模式、语言（跟随系统 / 简体中文 / English）、天气开关和城市、局域网控制、已隐藏的应用、更改默认桌面、打开其他桌面、系统设置。
- **局域网控制**（默认关闭）：打开后，同一局域网里的智能体、脚本或手机可以通过 HTTP 接口修改设置、打开应用。需要先用电视屏幕上的配对码配对。接口说明见 [docs/agent-api.md](docs/agent-api.md)。

## 隐私

没有广告、没有跟踪、不需要账号、不做统计。

- 只有可选的天气功能会主动联网：搜索城市时把城市名发给 Open-Meteo，查询天气时只发送城市的经纬度。部分老设备无法建立 HTTPS 连接，这时会改用 HTTP（只对 Open-Meteo 的两个域名放行，见 `res/xml/network_security_config.xml`）。
- 打开“局域网控制”后，暖屏会在局域网内监听端口（7676），只接受来自私有地址、已配对设备的请求，不主动向外发送任何数据。

## 构建

需要 JDK 17。

```
./gradlew assembleRelease
```

安装包在 `app/build/outputs/apk/release/`。release 包只有在找到签名文件并拿到密码时才会签名：签名文件 `nuanping.jks` 放在 `keystore/` 或上一级的 `../keystore/`；密码来自环境变量 `NP_KS_PASS`，或者签名文件旁边的 `nuanping.properties`（写一行 `password=...`）。否则生成未签名的安装包。签名文件不会提交到仓库。

## 安装并设为默认桌面

```
adb install -r app-release.apk
```

```
adb shell cmd package set-home-activity com.whyun.nuanping/.HomeActivity
```

不能用 adb 时，装好后按遥控器 Home 键，在弹出的选择框里选“暖屏”，再选“始终”。

恢复原来的桌面：在暖屏的“设置 → 更改默认桌面”里改回去，或者卸载：

```
adb uninstall com.whyun.nuanping
```

## 排查

- 首页崩溃过：查看崩溃记录（release 包不可调试，需要 root 或者改用 debug 包）：`/data/data/com.whyun.nuanping/files/last_crash.txt`
- 天气一直显示“暂时获取不到”：老盒子上 HTTPS 可能失败，程序会自动改用 HTTP；如果仍然失败，检查盒子能否上网。

## 已知限制

- 部分运营商或厂商定制的盒子不允许更换默认桌面，或者重启后会换回原桌面。这种情况只能用开机应用自带的“开机自启”。
- 壁纸暂时只有内置颜色，不能选图片。
