# 官网（website/）

暖屏的项目主页：纯静态 HTML/CSS，不需要构建，也没有 JavaScript。

- `index.html`：英文（默认）
- `zh/index.html`：简体中文
- `style.css`：两个页面共用的样式
- `img/`：图标、宣传图和截图（`en/`、`zh/` 分别对应两种语言），和 `fastlane/metadata/android/*/images/` 里的商店图一致；商店图更新后，把新图也复制到这里

## 本地预览

直接用浏览器打开 `index.html` 即可。

## 发布

用 Cloudflare Pages 发布：连接本仓库，构建命令留空（不需要构建），输出目录填 `website`。
