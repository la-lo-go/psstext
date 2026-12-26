// Renders the Google Play images and the social images from the launcher icon and the raw app screenshots.
// Usage: node tools/store-assets/generate.cjs (needs Playwright with Chromium, and the network for the font).
// Input: screens/<language>/*.png, 1080x2400 screenshots of the demo data. Never use real chats.
const { readFileSync, mkdirSync } = require('fs');
const { dirname, join } = require('path');
const { chromium } = require('playwright');

const root = join(__dirname, '..', '..');
const res = join(root, 'app/src/main/res');
const mark = readFileSync(join(res, 'drawable/ic_launcher_foreground.xml'), 'utf8').match(/pathData="([^"]+)"/)[1];
const brand = readFileSync(join(res, 'values/ic_launcher_background.xml'), 'utf8').match(/#[0-9A-Fa-f]{6}/)[0];

const C = { teal: brand, deep: '#003D36', mint: '#A6F2E0', butter: '#FFD95A', coral: '#FF8566', ink: '#00211D', white: '#FFFFFF' };
const screen = (lang, name) => `data:image/png;base64,${readFileSync(join(__dirname, 'screens', lang, `${name}.png`)).toString('base64')}`;
const css = `@import url('https://fonts.googleapis.com/css2?family=Google+Sans+Flex:wdth,wght,ROND@25..151,1..1000,0..100');
*{box-sizing:border-box;margin:0}body{font-family:'Google Sans Flex',sans-serif;overflow:hidden;position:relative;width:100vw;height:100vh}
h1{font-weight:760;font-stretch:112%;font-variation-settings:'ROND' 100;letter-spacing:-.025em;line-height:1.02;text-wrap:balance}
p{font-weight:520;font-variation-settings:'ROND' 100;letter-spacing:-.005em;line-height:1.25;text-wrap:balance}
i{position:absolute;display:block;border-radius:99px}img{display:block}svg{flex:none}`;

// Frames in store order. Google Play shows the first three without a scroll. `name` is the raw screenshot.
const FRAMES = [
    { name: 'home', bg: C.teal, fg: C.white, bar: '#1C9182', 'en-US': ['Voice notes, already written', 'No minute limit and no account'], 'es-ES': ['Tus notas de voz,<br>ya escritas', 'Sin límite de minutos y sin cuenta'] },
    { name: 'models', bg: C.deep, fg: C.white, bar: '#00594F', 'en-US': ['The AI runs on your phone', 'Six models to choose from, no cloud'], 'es-ES': ['La IA funciona en tu móvil', 'Seis modelos para elegir, sin nube'] },
    { name: 'notification', bg: C.butter, fg: C.ink, bar: '#F0BC1F', 'en-US': ['Read it in the notification', 'Without opening the chat'], 'es-ES': ['Léela en la notificación', 'Sin abrir el chat'] },
    { name: 'group', bg: C.mint, fg: C.ink, bar: '#6FDBC4', 'en-US': ['Catch up with the group in silence', 'Each note shows who sent it'], 'es-ES': ['Ponte al día con el grupo en silencio', 'Cada nota muestra quién la envió'] },
    { name: 'player', bg: C.coral, fg: C.ink, bar: '#F2643F', 'en-US': ['Follow the voice word by word', 'Tap a word to hear it'], 'es-ES': ['Sigue la voz palabra a palabra', 'Toca una palabra para oírla'] },
    { name: 'search', bg: C.butter, fg: C.ink, bar: '#F0BC1F', 'en-US': ['Find what they told you', 'Search inside every voice note'], 'es-ES': ['Encuentra lo que te dijeron', 'Busca dentro de cada nota de voz'] },
    { name: 'translation', bg: C.mint, fg: C.ink, bar: '#6FDBC4', 'en-US': ['Translated on your phone', 'With the original one tap away'], 'es-ES': ['Traducidas en tu móvil', 'Con el original a un toque'] },
];
// One wave runs behind all the frames, so the set reads as one strip.
const wave = (x) => 0.5 + 0.28 * Math.sin(x * 0.55) + 0.22 * Math.sin(x * 1.37 + 1);

function frame(f, i, lang) {
    const n = 12, step = 1080 / n;
    const bars = Array.from({ length: n }, (_, k) => {
        const h = 155 + 105 * wave(i * n + k);
        return `<i style="left:${k * step + 21}px;width:${step - 42}px;top:${640 - h}px;height:1700px;background:${f.bar}"></i>`;
    }).join('');
    const [title, sub] = f[lang];
    return `<body style="background:${f.bg};color:${f.fg}">${bars}
<div style="position:absolute;left:72px;right:60px;top:76px"><h1 style="font-size:96px">${title}</h1><p style="font-size:42px;margin-top:22px">${sub}</p></div>
<img src="${screen(lang, f.name)}" style="position:absolute;left:92px;top:490px;width:896px;border-radius:64px;box-shadow:0 24px 60px #00211d38"></body>`;
}

const HERO = {
    'en-US': { title: 'Voice notes,<br>already<br>written', sub: 'By AI models that run on your phone', free: 'Completely free', local: 'The AI runs on<br>your phone' },
    'es-ES': { title: 'Tus notas<br>de voz,<br>ya escritas', sub: 'Con modelos de IA que funcionan en tu móvil', free: 'Completamente gratis', local: 'La IA funciona<br>en tu móvil' },
};
// The launcher bubble shape: round, with a square bottom-left corner. The mirrored one answers it.
const bubble = (x, y, w, h, bg, body, mirror) => `<div style="position:absolute;left:${x}px;top:${y}px;width:${w}px;height:${h}px;background:${bg};border-radius:${h / 2.6}px;border-bottom-${mirror ? 'right' : 'left'}-radius:0">${body}</div>`;
function voice(w, h, color, n = 11) {
    const envelope = [0.25, 0.5, 0.9, 0.6, 1, 0.72, 0.42, 0.8, 0.95, 0.5, 0.3];
    const step = (w * 0.76) / n;
    return Array.from({ length: n }, (_, k) => {
        const b = h * 0.6 * envelope[k];
        return `<i style="left:${w * 0.12 + k * step + step * 0.22}px;width:${step * 0.56}px;top:${(h - b) / 2}px;height:${b}px;background:${color}"></i>`;
    }).join('');
}
const text = (w, h, color) => [0.76, 0.68, 0.74, 0.42].map((l, k) => `<i style="left:${w * 0.12}px;width:${w * l}px;top:${h * (0.22 + k * 0.163)}px;height:${h * 0.075}px;background:${color}"></i>`).join('');
const pair = (x, y, s) => bubble(x, y, 330 * s, 190 * s, C.butter, voice(330 * s, 190 * s, C.ink)) + bubble(x + 90 * s, y + 210 * s, 330 * s, 190 * s, C.white, text(330 * s, 190 * s, C.teal), true);

const feature = (l) => `<body style="background:${C.teal};color:#fff">
<div style="position:absolute;left:64px;top:0;width:480px;height:500px;display:flex;flex-direction:column;justify-content:center"><h1 style="font-size:66px">${HERO[l].title}</h1><p style="font-size:29px;margin-top:20px;color:${C.mint}">${HERO[l].sub}</p></div>${pair(560, 62, 0.94)}</body>`;

// The launcher shows the center 72dp of the 108dp canvas. Google Play rounds the corners itself, so the icon is a full square.
const icon = `<body style="background:${C.teal}"><svg width="512" height="512" viewBox="18 18 72 72"><path fill="#fff" fill-rule="evenodd" d="${mark}"/></svg></body>`;
const logo = (s, color) => `<div style="display:flex;align-items:center;gap:${s * 0.28}px"><svg width="${s}" height="${s}" viewBox="33 30.5 44 44"><path fill="${color}" fill-rule="evenodd" d="${mark}"/></svg><b style="font-size:${s * 0.86}px;font-weight:720;font-stretch:112%;font-variation-settings:'ROND' 100;letter-spacing:-.03em">Psstext</b></div>`;
// Google Play advises against price words in its images, so only the social images say that the app is free.
const pill = (l, size, style, bg = C.mint) => `<b style="position:absolute;${style};background:${bg};color:${C.ink};font-size:${size}px;font-weight:720;font-stretch:112%;font-variation-settings:'ROND' 100;letter-spacing:-.02em;line-height:1;padding:.5em .8em .56em;border-radius:99px;white-space:nowrap">${HERO[l].free}</b>`;
const wide = (l) => `<body style="background:${C.teal};color:#fff"><div style="position:absolute;left:80px;top:72px">${logo(64, '#fff')}</div>
<div style="position:absolute;left:80px;bottom:76px;width:620px"><h1 style="font-size:84px">${HERO[l].title}</h1><p style="font-size:36px;margin-top:24px;color:${C.mint}">${HERO[l].sub}</p></div>${pair(748, 164, 1.07)}${pill(l, 36, 'right:80px;top:68px')}</body>`;
const square = (l) => `<body style="background:${C.teal};color:#fff"><div style="position:absolute;left:80px;top:76px">${logo(64, '#fff')}</div>
<h1 style="position:absolute;left:80px;top:208px;width:900px;font-size:112px">${HERO[l].title}</h1>
${pill(l, 42, 'right:80px;top:68px')}${bubble(80, 600, 440, 250, C.butter, voice(440, 250, C.ink))}${bubble(540, 740, 470, 270, C.white, text(470, 270, C.teal), true)}</body>`;

const squareLocal = (l) => `<body style="background:${C.butter};color:${C.ink}"><div style="position:absolute;left:80px;top:76px">${logo(64, C.ink)}</div>
<h1 style="position:absolute;left:80px;top:196px;font-size:112px">${HERO[l].local}</h1>${pill(l, 52, 'left:80px;top:462px', C.white)}
<div style="position:absolute;left:110px;top:620px;width:860px;height:700px;border-radius:56px;overflow:hidden;box-shadow:0 24px 60px #00211d38"><img src="${screen(l, 'models')}" style="width:860px;margin-top:-440px"></div></body>`;

(async () => {
    const browser = await chromium.launch();
    const render = async (file, width, height, body) => {
        const page = await browser.newPage({ viewport: { width, height } });
        await page.setContent(`<!doctype html><style>${css}</style>${body}`, { waitUntil: 'networkidle' });
        // A missing font changes every line break, so stop instead of a render with the fallback.
        const fonts = await page.evaluate(() => document.fonts.ready.then((f) => f.size));
        if (!fonts) throw new Error('The font did not load.');
        mkdirSync(dirname(file), { recursive: true });
        await page.screenshot({ path: file });
        await page.close();
    };
    await render(join(root, 'fastlane/metadata/android/en-US/images/icon.png'), 512, 512, icon);
    for (const lang of ['en-US', 'es-ES']) {
        const store = join(root, 'fastlane/metadata/android', lang, 'images');
        const social = join(__dirname, 'social', lang);
        for (const [i, f] of FRAMES.entries()) await render(join(store, 'phoneScreenshots', `${i + 1}.png`), 1080, 1920, frame(f, i, lang));
        await render(join(store, 'featureGraphic.png'), 1024, 500, feature(lang));
        await render(join(social, 'wide.png'), 1280, 640, wide(lang));
        await render(join(social, 'square.png'), 1080, 1080, square(lang));
        await render(join(social, 'square-models.png'), 1080, 1080, squareLocal(lang));
    }
    await browser.close();
})();
