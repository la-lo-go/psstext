// Renders the Google Play icon and feature graphic from the launcher icon. Usage: node tools/store-assets/generate.cjs (needs Playwright with Chromium).
const { readFileSync } = require('fs');
const { join } = require('path');
const { chromium } = require('playwright');

const root = join(__dirname, '..', '..');
const res = join(root, 'app/src/main/res');
const out = join(root, 'fastlane/metadata/android/en-US/images');
const mark = readFileSync(join(res, 'drawable/ic_launcher_foreground.xml'), 'utf8').match(/pathData="([^"]+)"/)[1];
const background = readFileSync(join(res, 'values/ic_launcher_background.xml'), 'utf8').match(/#[0-9A-Fa-f]{6}/)[0];
// The launcher shows the center 72dp of the 108dp canvas. Google Play rounds the corners itself, so the icon is a full square.
const svg = (size) => `<svg width="${size}" height="${size}" viewBox="18 18 72 72"><path fill="#fff" fill-rule="evenodd" d="${mark}"/></svg>`;

const icon = svg(512);
const feature = `<div style="display:flex;align-items:center;justify-content:center;gap:16px;height:100%;color:#fff;font-family:Roboto,Arial,sans-serif">
  ${svg(330)}<div><div style="font-size:92px;font-weight:700;line-height:1.1">Psstext</div>
  <div style="font-size:36px;margin-top:12px">Voice notes to text,<br>on your phone</div></div></div>`;

(async () => {
    const browser = await chromium.launch();
    for (const [name, width, height, body] of [['icon', 512, 512, icon], ['featureGraphic', 1024, 500, feature]]) {
        const page = await browser.newPage({ viewport: { width, height } });
        await page.setContent(`<body style="margin:0;height:100vh;background:${background}">${body}</body>`);
        await page.screenshot({ path: join(out, `${name}.png`) });
    }
    await browser.close();
})();
