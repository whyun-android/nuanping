# 局域网控制接口（设计稿）

状态：已实现（0.2.0 之后的版本）。代码在 `LanServer.java`（HTTP 服务、配对、安全检查）和 `LanApi.java`（各个接口）。

## 目标

让同一局域网里的智能体、脚本或手机 App 通过 HTTP 修改暖屏的设置，不用拿遥控器一项项点。例如：

> “把开机应用设成某某视频，倒计时 5 秒，打开大字模式，隐藏除了这三个以外的所有应用，桌面名字改成‘爸妈的电视’。”

不做的事：

- 不连云端，不需要账号，不主动向外发送任何数据。
- 不提供异地远程控制。云端的聊天智能体访问不到家里的局域网，需要家里有一个桥接（例如电脑上的 MCP 服务），这不在本文范围内。
- 不能安装、卸载应用，不能改系统设置。接口只能改暖屏自己的配置，外加“打开某个应用”“回到首页”两个动作。

## 在电视上怎么打开

设置里新增一组“局域网控制”：

| 设置项 | 说明 |
|---|---|
| 允许局域网控制 | 开关，**默认关闭**。关闭时不监听任何端口。 |
| 地址 | 只读，显示 `http://192.168.1.23:7676`。没有网络时显示“未连接网络”。 |
| 配对新设备 | 屏幕上弹出 6 位配对码，5 分钟内有效。 |
| 已配对设备 | 列出每个客户端的名称和最近使用时间，选中后可以撤销。 |

配对码只显示在电视屏幕上，所以配对时必须有人在电视前操作。这是整个方案安全性的基础。

## 连接方式

- 地址：`http://<电视IP>:7676/api/v1/...`。7676 被占用时依次尝试 7677～7680，以设置里显示的为准。
- 自动发现：用 Android NSD 广播服务类型 `_nuanping._tcp`，服务名是桌面名称。
- 请求和响应都是 JSON，UTF-8 编码。
- 除 `GET /info` 和 `POST /pair` 外，所有接口都要带请求头 `Authorization: Bearer <token>`。

## 接口一览

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/v1/info` | 基本信息，不需要令牌 |
| POST | `/api/v1/pair` | 用配对码换令牌 |
| DELETE | `/api/v1/pair` | 撤销当前令牌 |
| GET | `/api/v1/settings` | 读取全部设置 |
| PATCH | `/api/v1/settings` | 修改部分设置 |
| GET | `/api/v1/apps` | 已安装的应用，以及各自是否常用、是否隐藏 |
| PUT | `/api/v1/favorites` | 设置常用应用及顺序（整体替换） |
| PUT | `/api/v1/hidden` | 设置隐藏应用（整体替换） |
| GET | `/api/v1/weather/cities?q=` | 搜索天气城市 |
| GET | `/api/v1/config` | 导出整份配置 |
| PUT | `/api/v1/config` | 导入整份配置 |
| POST | `/api/v1/actions/open` | 在电视上打开某个应用 |
| POST | `/api/v1/actions/home` | 让电视回到暖屏首页 |

### GET /info

不需要令牌。只返回不敏感的信息，用来确认“这是暖屏”以及是否正在等待配对。

```json
{
  "app": "NuanPing",
  "version": "0.3.0",
  "api": 1,
  "name": "爸妈的电视",
  "pairing": false,
  "defaultHome": true
}
```

- `pairing` 为 `true` 表示电视上正显示配对码。
- `defaultHome` 表示暖屏是不是默认桌面。Android 10 及以上，暖屏不是默认桌面时动作接口用不了（见“动作”）。

### POST /pair

```json
{ "code": "482913", "client": "Claude Code @ 书房电脑" }
```

成功：

```json
{ "token": "9f3c…（64 位十六进制）" }
```

- 配对码用过一次就失效。
- 连续输错 5 次，配对码立即作废，需要在电视上重新生成。
- 最多保存 8 个令牌，超过时提示先在电视上撤销旧的。
- `client` 是给人看的名字，显示在“已配对设备”里，最长 40 个字符。

### GET /settings

```json
{
  "startupApp": "com.example.tv",
  "openAtBoot": true,
  "countdown": 3,
  "openOnHome": false,
  "wallpaper": "warm_night",
  "largeText": false,
  "language": "system",
  "homeName": null,
  "weather": {
    "enabled": true,
    "city": { "name": "杭州", "lat": 30.29, "lon": 120.16 }
  }
}
```

| 字段 | 类型 | 取值 |
|---|---|---|
| `startupApp` | 字符串或 null | 已安装应用的包名 |
| `openAtBoot` | 布尔 | 开机后是否自动打开开机应用 |
| `countdown` | 整数 | `0`、`3`、`5`、`10`（秒） |
| `openOnHome` | 布尔 | 每次按 Home 键都自动打开开机应用 |
| `wallpaper` | 字符串 | `warm_night`、`deep_sea`、`dusk`、`pine`、`black` |
| `largeText` | 布尔 | 大字模式 |
| `language` | 字符串 | `system`（跟随系统）、`zh`、`en` |
| `homeName` | 字符串或 null | 首页显示的名称，null 表示用默认名称；最长 20 个字符 |
| `weather.enabled` | 布尔 | 是否显示天气 |
| `weather.city` | 对象或 null | 先用 `/weather/cities` 搜索，再把结果原样写入 |

### PATCH /settings

只传要改的字段，其他字段不变。返回修改后的完整设置，格式同 `GET /settings`。

```json
{ "startupApp": "com.example.tv", "countdown": 5, "largeText": true, "homeName": "爸妈的电视" }
```

- 任何一个字段不合法，整个请求都不生效，返回 400，并指出是哪个字段。
- 不认识的字段也返回 400，方便发现拼写错误。
- `startupApp` 必须是已安装、能打开的应用，否则返回 404。设成开机应用的应用如果是隐藏的，会自动取消隐藏。
- 设置 `weather.city` 时，如果没有同时传 `weather.enabled`，会自动打开天气，和电视上选城市的行为一致。
- 修改立即生效：如果电视正停在暖屏界面，界面会马上刷新；改 `largeText` 或 `language` 会重新加载当前界面（不会触发开机倒计时）。

### GET /apps

```json
{
  "apps": [
    { "package": "com.example.tv", "label": "某某视频", "favorite": true, "hidden": false, "startup": true },
    { "package": "com.example.game", "label": "小游戏", "favorite": false, "hidden": true, "startup": false }
  ],
  "favorites": ["com.example.tv", "com.example.music"],
  "maxFavorites": 12
}
```

`apps` 按名称排序，包含隐藏的应用，不包含暖屏自己。`favorites` 是首页上的顺序。

### PUT /favorites

```json
{ "packages": ["com.example.tv", "com.example.music", "com.example.news"] }
```

- 整体替换，数组顺序就是首页顺序。
- 最多 12 个；超过或有重复时返回 400，包含未安装的包名时返回 404。
- 包含隐藏应用时，自动把它取消隐藏。

返回格式同 `GET /apps`。

### PUT /hidden

```json
{ "packages": ["com.example.game", "com.example.shop"] }
```

- 整体替换；包含未安装的包名时返回 404。
- 被隐藏的应用自动从常用里移除，和电视上的操作一致。
- 不能隐藏当前的开机应用，否则返回 409。

返回格式同 `GET /apps`。

### GET /weather/cities?q=杭州

和电视上搜索城市一样，会把搜索词发给 Open-Meteo。结果语言跟随暖屏的界面语言。

```json
{
  "cities": [
    { "name": "杭州", "region": "浙江, 中国", "lat": 30.29, "lon": 120.16 }
  ]
}
```

把选中的那一项按 `{"weather": {"city": {"name", "lat", "lon"}}}` 的格式传给 `PATCH /settings`。

### GET /config 与 PUT /config

用于备份，或者把一台电视的配置复制到另一台。

```json
{
  "format": "nuanping-config",
  "version": 1,
  "settings": { "...": "同 GET /settings" },
  "favorites": ["com.example.tv"],
  "hidden": ["com.example.game"]
}
```

导入时：

- `settings`、`favorites`、`hidden` 三部分都可以省略，省略的部分保持不变；`settings` 里也可以只放一部分字段。
- 天气城市也会被覆盖。
- 目标电视上没装的应用会被跳过，并在返回结果里列出来。
- 开机应用或常用应用出现在隐藏列表里时返回 409，什么都不改。

```json
{ "ok": true, "skipped": ["com.example.music"] }
```

### POST /actions/open 与 POST /actions/home

```json
{ "package": "com.example.tv" }
```

- `open`：在电视上打开这个应用，返回 `{"ok": true}`。
- `home`：回到暖屏首页，不需要请求体。这样回到首页不会触发开机倒计时。
- **Android 10 及以上，暖屏必须是默认桌面**：系统不允许后台应用打开界面，只对默认桌面例外。暖屏不是默认桌面时返回 409 `not_default_home`，可以先用 `GET /info` 里的 `defaultHome` 判断。Android 9 及以下没有这个限制。

## 错误格式

```json
{ "error": { "code": "invalid_field", "field": "countdown", "message": "countdown must be one of 0, 3, 5, 10" } }
```

| HTTP 状态码 | `code` | 含义 |
|---|---|---|
| 400 | `bad_request` / `invalid_json` / `invalid_field` | 请求格式不对、请求体不是合法 JSON，或字段值不合法 |
| 401 | `unauthorized` | 没有令牌，或令牌已被撤销 |
| 403 | `bad_code` | 配对码错误 |
| 403 | `forbidden_host` | `Host` 头不是 IP、localhost 或 `.local` 主机名 |
| 404 | `not_found` / `app_not_installed` | 路径不存在，或应用没有安装 |
| 405 | `method_not_allowed` | 这个路径不支持该请求方法 |
| 409 | `conflict` | 与现有状态冲突，例如隐藏开机应用、已配对设备满 8 个 |
| 409 | `not_default_home` | 动作接口要求暖屏是默认桌面 |
| 413 | `too_large` | 请求头超过 8 KB 或请求体超过 64 KB |
| 415 | `unsupported_media_type` | 有请求体但 `Content-Type` 不是 `application/json` |
| 429 | `too_many_attempts` | 配对码输错 5 次，已作废 |
| 500 | `launch_failed` / `internal` | 系统拒绝打开应用，或内部错误 |
| 502 / 504 | `upstream_failed` | 搜索天气城市时 Open-Meteo 出错或超时 |
| 503 | `pairing_closed` | 电视上当前没有显示配对码，或配对码已过期 |

`message` 固定用英文，方便智能体理解；电视界面上不显示这些错误。

## 安全设计

| 风险 | 措施 |
|---|---|
| 局域网里的其他设备乱改 | 默认关闭；必须用电视屏幕上的配对码换令牌；令牌可以随时撤销。 |
| 暴力猜配对码 | 6 位数字，5 分钟有效，输错 5 次作废。 |
| 局域网里浏览器打开的恶意网页发请求 | 不返回任何 CORS 头，网页读不到响应；有请求体时必须是 `application/json`，浏览器发这种跨站请求要先预检，而服务不响应预检；除配对外所有接口都要令牌。 |
| DNS 重绑定 | 校验 `Host` 头，只接受 IP 地址、localhost 或 `.local` 主机名。 |
| 来自公网的连接（比如路由器做了端口映射） | 只接受来自本机和私有地址（10/8、172.16/12、192.168/16、169.254/16、IPv6 fc00::/7 和 fe80::/10）的连接，其他直接断开。 |
| 令牌在局域网中被抓包 | 使用 HTTP 明文。家庭网络下可以接受，文档里写明；不做 HTTPS（老设备上自签证书很难用）。 |
| 令牌泄露后长期有效 | 电视上能看到每个令牌最近的使用时间，随时撤销；关闭“允许局域网控制”会清空所有令牌。 |

令牌在电视上只保存 SHA-256 哈希，不保存明文。

## 实现要点

- 用 Java 自带的 `ServerSocket` 写最小 HTTP/1.1 服务：只支持带 `Content-Length` 的请求体，响应后关闭连接，不引入任何第三方库。JSON 用系统自带的 `org.json`。
- 服务在独立线程里运行，读写配置都通过现有的 `Prefs`。配置改动后通知主线程，让正在显示的界面刷新。
- 服务跟随应用进程：`App.onCreate` 时如果开关是打开的就启动；不做前台服务，也不做保活。暖屏是桌面，进程通常不会被系统回收。在内存很小的盒子上，看视频时进程被回收的话接口会暂时连不上，回到桌面后恢复。
- 网络变化（换 Wi-Fi、重新拿到 IP）和桌面名称变化时，重新注册 NSD。设置里的地址每次打开设置页时重新读取。
- 清单里不需要新增权限：`INTERNET` 已经有了，NSD 不需要额外权限。
- 隐私说明（README、官网）补了一条：打开“局域网控制”后，暖屏会在局域网内监听端口，仍然不主动向外发送数据。
- 新增约 1200 行代码，未签名的 release 包 91,704 字节，仍在 100 KB 以内。

## 智能体使用示例

```
curl http://192.168.1.23:7676/api/v1/info
```

```
curl -X POST http://192.168.1.23:7676/api/v1/pair -H "Content-Type: application/json" -d "{\"code\":\"482913\",\"client\":\"my laptop\"}"
```

```
curl http://192.168.1.23:7676/api/v1/apps -H "Authorization: Bearer <token>"
```

```
curl -X PATCH http://192.168.1.23:7676/api/v1/settings -H "Authorization: Bearer <token>" -H "Content-Type: application/json" -d "{\"startupApp\":\"com.example.tv\",\"largeText\":true}"
```

建议智能体按这个顺序做：

1. `GET /info` 确认电视在线，读出版本号。
2. 没有令牌时，请用户在电视上点“配对新设备”，把屏幕上的配对码告诉智能体，然后调用 `POST /pair`。
3. 先用 `GET /apps` 拿到包名，不要猜包名。
4. 修改前先 `GET /config` 备份，改完后把改了什么告诉用户。
5. 用动作接口前先看 `GET /info` 的 `defaultHome`。

## 验证记录

2026-11-29 在 MuMu 模拟器（Android 12）上，从同一局域网的另一台电脑测试通过：

- 配对：正确配对码换到令牌；错误配对码返回 403；配对码用过后再用返回 503；撤销后令牌返回 401。
- 校验：非法 `countdown`、未知字段返回 400；缺少 JSON 的 `Content-Type` 返回 415；伪造 `Host` 返回 403；常用里有未安装的应用返回 404；隐藏开机应用返回 409；重复包名返回 400。
- 生效：改桌面名称、大字模式后首页立即刷新，没有触发开机倒计时；设置页的“已配对设备”数量在配对后自动更新。
- 导入：未安装的开机应用和常用应用被跳过，并在 `skipped` 里列出。
- 天气城市搜索正常返回结果。
- 动作：暖屏是默认桌面时，暖屏在后台也能打开应用、回到首页；不是默认桌面时返回 409 `not_default_home`。
