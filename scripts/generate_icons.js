/**
 * Draws the Spectralssic logo (the ghost with headphones) and writes every icon made from it:
 * Android launcher icons in six colors, notification icon, Windows icon and README images.
 *
 * Usage: node scripts/generate_icons.js   (Windows; needs Edge and ffmpeg)
 */
const fs = require('fs');
const path = require('path');
const { execFileSync } = require('child_process');

const ROOT = path.join(__dirname, '..');
const RES = path.join(ROOT, 'app/src/main/res');
const LOGO = path.join(ROOT, 'assets/logo');
const EDGE = 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe';
const WORK = path.join(ROOT, 'desktop/build/icons');
const INK = '#140A26';

// body: top, middle and bottom; accent: light and strong; bg: behind the ghost
const COLORS = {
  purple: { body: ['#C9A2FF', '#9257F5', '#6A2FD8'], accent: ['#DCC2FF', '#8A4DFF'], bg: '#0B0614' },
  blue: { body: ['#A2D2FF', '#4C97F5', '#2560CF'], accent: ['#C2E4FF', '#3B8CFF'], bg: '#060B14' },
  pink: { body: ['#FFB0D6', '#F55FA5', '#CF2F7C'], accent: ['#FFD0E6', '#FF4D9D'], bg: '#14060C' },
  green: { body: ['#A8F0C4', '#3FC27F', '#1E8F58'], accent: ['#C8FADB', '#2BC47A'], bg: '#06140A' },
  orange: { body: ['#FFD0A0', '#F58B3C', '#CF5E1A'], accent: ['#FFE2C2', '#FF8126'], bg: '#140A06' },
  mono: { body: ['#D2D2DA', '#94949F', '#5C5C68'], accent: ['#FFFFFF', '#C9C9D2'], bg: '#000000' },
};

const mirror = (s) => s + `<g transform="matrix(-1 0 0 1 512 0)">${s}</g>`;
const BODY =
  'M138 430V246a118 118 0 0 1 236 0V430c0 26-26 30-39 8c-10-16-30-16-40 0c-10 18-28 18-39 0c-10-18-29-18-39 0c-10 16-30 16-40 0c-13-22-39-18-39-8z';
const HAIR_BACK =
  'M256 92C150 92 104 160 110 250C112 290 104 312 92 330C116 330 134 320 144 306H368C378 320 396 330 420 330C408 312 400 290 402 250C408 160 362 92 256 92Z';
const HAIR_SIDE =
  'M262 88C160 86 104 150 110 244C112 282 104 304 90 324C122 322 142 304 150 276C156 262 158 246 166 232C166 250 164 262 160 274C186 256 198 236 204 212C206 226 204 238 200 250C226 232 246 208 262 180Z';
const BAND = 'M104 240C96 124 164 64 256 64S416 124 408 240';
const EYES = 'M184 284Q211 307 238 284M274 284Q301 307 328 284';
const SMILE = 'M236 338Q256 352 276 336';

function ghost(color, { detailed }) {
  const stroke = (d, w) =>
    `<path d="${d}" stroke="${INK}" stroke-width="${w}" stroke-linecap="round" fill="none"/>`;
  const lines = mirror(
    '<path d="M240 108C196 116 158 146 142 200M250 120C222 134 200 158 190 186" stroke="#A3A9D6" stroke-width="6" stroke-linecap="round" fill="none"/>'
  );
  const cup =
    `<rect x="66" y="204" width="76" height="132" rx="34" fill="url(#accent)"/>` +
    (detailed ? `<rect x="92" y="234" width="16" height="62" rx="8" fill="${INK}" opacity=".55"/>` : '');
  return (
    `<path fill="#8F95C6" d="${HAIR_BACK}"/><path fill="url(#body)" d="${BODY}"/>` +
    mirror(`<path fill="url(#hair)" d="${HAIR_SIDE}"/>`) +
    (detailed ? lines : '') +
    `<path d="${BAND}" stroke="${color.bg}" stroke-width="38" fill="none"/>` +
    `<path d="${BAND}" stroke="url(#accent)" stroke-width="22" stroke-linecap="round" fill="none"/>` +
    mirror(cup) +
    stroke(EYES, detailed ? 12 : 18) +
    (detailed ? stroke(SMILE, 8) : '')
  );
}

/** One color, for themed icons and notifications: gaps do the work of the outlines. */
function silhouette() {
  const cup = '<rect x="66" y="204" width="76" height="132" rx="34" fill="#fff"/>';
  const cupGap = '<rect x="52" y="190" width="104" height="160" rx="48" fill="#000"/>';
  return (
    `<mask id="b"><rect width="512" height="512" fill="#fff"/>` +
    mirror(`<path d="${HAIR_SIDE}" fill="#000" stroke="#000" stroke-width="15"/>`) + mirror(cupGap) +
    `<path d="${EYES}" stroke="#000" stroke-width="18" stroke-linecap="round" fill="none"/></mask>` +
    `<mask id="h"><rect width="512" height="512" fill="#fff"/>${mirror(cupGap)}` +
    `<path d="${BAND}" stroke="#000" stroke-width="44" fill="none"/></mask>` +
    `<path fill="#fff" d="${BODY}" mask="url(#b)"/>` +
    `<g mask="url(#h)">${mirror(`<path fill="#fff" d="${HAIR_SIDE}"/>`)}</g>` +
    `<path d="${BAND}" stroke="#fff" stroke-width="20" stroke-linecap="round" fill="none"/>` + mirror(cup)
  );
}

function svg(color, content) {
  const stops = (list) =>
    list.map((c, i) => `<stop offset="${i / (list.length - 1)}" stop-color="${c}"/>`).join('');
  return (
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512"><defs>` +
    `<linearGradient id="body" x1="0" y1="0" x2="0" y2="1">${stops(color.body)}</linearGradient>` +
    `<linearGradient id="accent" x1="0" y1="0" x2="0" y2="1">${stops(color.accent)}</linearGradient>` +
    `<linearGradient id="hair" x1="0" y1="0" x2="0" y2="1">${stops(['#FFFFFF', '#BFC3E6'])}</linearGradient>` +
    `<radialGradient id="glow"><stop offset="0" stop-color="${color.accent[1]}" stop-opacity=".6"/>` +
    `<stop offset="1" stop-color="${color.accent[1]}" stop-opacity="0"/></radialGradient></defs>${content}</svg>\n`
  );
}

const scaled = (s, content) =>
  `<g transform="translate(256 256) scale(${s}) translate(-256 -257)">${content}</g>`;
const GLOW = '<circle cx="256" cy="256" r="250" fill="url(#glow)"/>';
const square = (color, rx) => `<rect width="512" height="512" rx="${rx}" fill="${color.bg}"/>`;

// The launcher may crop an adaptive icon to its central 66 %, so the ghost stays inside that.
const ADAPTIVE = 0.74;
const SHAPES = { mono_shape: svg(COLORS.purple, scaled(ADAPTIVE, silhouette())) };
SHAPES.notification = svg(COLORS.purple, scaled(1.1, silhouette()));
for (const [name, color] of Object.entries(COLORS)) {
  SHAPES[`foreground_${name}`] = svg(color, scaled(ADAPTIVE, GLOW + ghost(color, { detailed: true })));
  SHAPES[`icon_${name}`] = svg(color, square(color, 116) + GLOW + scaled(0.94, ghost(color, { detailed: true })));
}
const main = COLORS.purple;
SHAPES.round = svg(main, `<circle cx="256" cy="256" r="256" fill="${main.bg}"/>${GLOW}` + scaled(0.84, ghost(main, { detailed: true })));
SHAPES.small = svg(main, square(main, 100) + scaled(1.08, ghost(main, { detailed: false })));
SHAPES.full = svg(main, square(main, 0) + GLOW + scaled(0.9, ghost(main, { detailed: true })));

fs.rmSync(WORK, { recursive: true, force: true });
fs.mkdirSync(WORK, { recursive: true });
fs.mkdirSync(LOGO, { recursive: true });

function capture(html, out, width, height) {
  const page = path.join(WORK, 'page.html');
  fs.writeFileSync(page, `<meta charset="utf-8"><style>body{margin:0;overflow:hidden}</style>${html}`);
  execFileSync(EDGE, [
    '--headless', '--disable-gpu', '--hide-scrollbars', '--default-background-color=00000000',
    `--user-data-dir=${path.join(WORK, 'edge')}`, `--window-size=${width},${height}`,
    `--screenshot=${out}`, `file:///${page.replace(/\\/g, '/')}`,
  ], { stdio: 'ignore' });
  if (!fs.existsSync(out)) throw new Error(`Edge wrote nothing for ${out}`);
}

const big = (name) => path.join(WORK, `${name}.png`);
for (const [name, source] of Object.entries(SHAPES)) {
  capture(`<div style="width:1024px;height:1024px">${source}</div>`, big(name), 1024, 1024);
}

function png(name, size, target) {
  fs.mkdirSync(path.dirname(target), { recursive: true });
  execFileSync('ffmpeg', ['-v', 'error', '-y', '-i', big(name), '-vf',
    `premultiply=inplace=1,scale=${size}:${size}:flags=area,unpremultiply=inplace=1`, '-pix_fmt', 'rgba', target]);
}

// Android
const DENSITIES = { ldpi: 0.75, mdpi: 1, hdpi: 1.5, xhdpi: 2, xxhdpi: 3, xxxhdpi: 4 };
for (const [density, k] of Object.entries(DENSITIES)) {
  const at = (file) => path.join(RES, `mipmap-${density}`, file);
  png('icon_purple', 48 * k, at('ic_launcher.png'));
  png('round', 48 * k, at('ic_launcher_round.png'));
  if (density === 'ldpi') continue;
  png('foreground_purple', 108 * k, at('ic_launcher_foreground.png'));
  png('mono_shape', 108 * k, at('ic_launcher_monochrome.png'));
}
for (const name of Object.keys(COLORS)) {
  png(`foreground_${name}`, 432, path.join(RES, `drawable-nodpi/ic_fg_${name}.png`));
}
png('foreground_purple', 432, path.join(RES, 'drawable/ic_launcher_foreground.png'));
png('mono_shape', 432, path.join(RES, 'drawable/ic_launcher_monochrome.png'));
png('notification', 512, path.join(RES, 'drawable/ic_launcher_nobg.png'));
png('notification', 512, path.join(RES, 'drawable/echomusicnotification.png'));
png('icon_purple', 512, path.join(RES, 'drawable/icon.png'));
png('full', 512, path.join(RES, 'drawable/spectralssic_logo.png'));

// Windows: small sizes use a simpler drawing, or the details turn into noise
png('icon_purple', 256, path.join(ROOT, 'desktop/src/main/composeResources/drawable/app_icon.png'));
const sizes = [16, 20, 24, 32, 40, 48, 64, 128, 256];
const images = sizes.map((size) => {
  const file = path.join(WORK, `ico-${size}.png`);
  png(size <= 40 ? 'small' : 'icon_purple', size, file);
  return fs.readFileSync(file);
});
const header = Buffer.alloc(6 + 16 * sizes.length);
header.writeUInt16LE(1, 2);
header.writeUInt16LE(sizes.length, 4);
let offset = header.length;
images.forEach((image, i) => {
  const at = 6 + 16 * i;
  header.writeUInt8(sizes[i] % 256, at);
  header.writeUInt8(sizes[i] % 256, at + 1);
  header.writeUInt16LE(1, at + 4);
  header.writeUInt16LE(32, at + 6);
  header.writeUInt32LE(image.length, at + 8);
  header.writeUInt32LE(offset, at + 12);
  offset += image.length;
});
fs.writeFileSync(path.join(ROOT, 'desktop/icons/spectralssic.ico'), Buffer.concat([header, ...images]));

// Repository
png('full', 512, path.join(ROOT, 'assets/icon_512.png'));
for (const name of Object.keys(COLORS)) {
  fs.writeFileSync(path.join(LOGO, `icon-${name}.svg`), SHAPES[`icon_${name}`]);
}
fs.writeFileSync(path.join(LOGO, 'monochrome.svg'), SHAPES.notification);
fs.writeFileSync(path.join(LOGO, 'small.svg'), SHAPES.small);
capture(
  `<style>.b{width:1408px;height:520px;background:radial-gradient(circle at 24% 50%,#3A2370,#0B0614 62%);` +
    `display:flex;align-items:center;gap:56px;font-family:'Segoe UI';color:#fff}.b svg{width:400px;margin-left:120px}` +
    `h1{font-size:108px;margin:0;font-weight:800;letter-spacing:-2px}p{font-size:34px;margin:6px 0 0;color:#CDB8FF}</style>` +
    `<div class="b">${svg(main, ghost(main, { detailed: true }))}<div><h1>Spectralssic</h1><p>Música para Android y Windows</p></div></div>`,
  path.join(ROOT, 'assets/banner.png'), 1408, 520
);
console.log('Icons written.');
