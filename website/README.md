# Website (website/)

The NuanPing project website. Plain static HTML/CSS with no build step. Only the features slideshow uses a small script (`carousel.js`); without JavaScript the slides can still be swiped left and right.

- `index.html`: English (default)
- `zh/index.html`: Simplified Chinese
- `style.css`: styles shared by both pages
- `carousel.js`: arrows, dots and keyboard navigation for the features slideshow
- `img/`: icon, feature graphic and screenshots (`en/` and `zh/` for each language). They are the same as the store images in `fastlane/metadata/android/*/images/`; when the store images change, copy the new ones here too.

## Preview

Open `index.html` in a browser.

## Deploy

Deployed with Cloudflare Pages: connect this repository, leave the build command empty (nothing to build), and set the output directory to `website`.
