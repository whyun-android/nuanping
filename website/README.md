# 官网（website/）

暖屏的项目主页：纯静态 HTML/CSS，不需要构建，也没有 JavaScript。

- `index.html`：英文（默认）
- `zh/index.html`：简体中文
- `style.css`：两个页面共用的样式
- `img/`：图标、宣传图和截图（`en/`、`zh/` 分别对应两种语言），和 `fastlane/metadata/android/*/images/` 里的商店图一致；商店图更新后，把新图也复制到这里

## 本地预览

直接用浏览器打开 `index.html` 即可。

## 发布

`.github/workflows/pages.yml` 会在 `main` 分支的 `website/` 有变化时，把这个目录发布到 GitHub Pages。第一次使用前，需要在 GitHub 仓库的 Settings → Pages 里把 Source 设成 “GitHub Actions”。发布后的地址是 `https://whyun-android.github.io/nuanping/`。
