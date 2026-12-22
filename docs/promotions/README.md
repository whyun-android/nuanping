# 暖屏推广帖草稿

每个平台一个文件：

1. [酷安](01-coolapk.md)
2. [小红书](02-xiaohongshu.md)
3. [B 站视频](03-bilibili.md)
4. [V2EX（分享创造）](04-v2ex.md)
5. [少数派（长文提纲）](05-sspai.md)
6. [知乎回答](06-zhihu.md)
7. [Reddit（r/AndroidTV、r/androidtvbox、r/fdroid、r/opensource）](07-reddit.md)
8. [XDA Forums（Android TV 板块）](08-xda.md)
9. [AlternativeTo](09-alternativeto.md)

发帖前要替换的内容：

- `【官网】`：Cloudflare Pages 上线后的地址。
- `【下载】`：GitHub Release 的 APK 地址，例如 `https://github.com/whyun-android/nuanping/releases/latest`。
- `【我的经历】`：写一两句你自己做这个软件的真实起因。真实经历比任何文案都管用；各平台文件里写的只是示例。
- 配图：每个平台文件开头的“配图”一节写了用哪几张、按什么顺序传。截图用 `fastlane/metadata/android/zh-CN/images/phoneScreenshots/`（中文）和 `en-US/`（英文）里的 4 张；封面、题图、小红书图片在 [images/](images/) 里。

配图文件（[images/](images/)）：

| 文件 | 尺寸 | 用在 |
|---|---|---|
| `zh-hero.png` | 1920×1080 | 酷安封面、知乎头图（可选） |
| `bilibili-cover.png` | 1920×1080 | B 站视频封面 |
| `sspai-header.png` | 1920×1080 | 少数派题图 |
| `en-hero.png` | 1920×1080 | Reddit、XDA 首图 |
| `xhs-0-cover.png` ~ `xhs-4-settings.png` | 1080×1440 | 小红书封面和图 2～5 |

这些图由 `images/src/` 里的 HTML 模板生成：改文字或样式后，在 yunny 上运行 `pwsh -File docs/promotions/images/src/render.ps1`（用本机 Edge 无头截图）重新生成。截图更新后也要重新运行一次。

各平台通用的几条：

- 第一句话就说清楚“给谁用、解决什么问题”，不要先讲技术。
- 主动说明限制：部分厂商、运营商定制的电视或盒子不让换默认桌面。
- 说清楚怎么换回原来的桌面，打消“装了改不回去”的顾虑。
- 不要在多个平台同一天发一模一样的内容；小红书、知乎对重复内容和外链比较敏感，链接放评论区或主页。
