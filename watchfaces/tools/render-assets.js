// Renders the watch faces' image resources (PNG) from SVG drawn here.
// Run from anywhere:  node watchfaces/tools/render-assets.js
// Needs Playwright with Chromium. The PNGs are committed, so the build itself does not run this.
const path = require('path');
const fs = require('fs');
const { chromium } = require('playwright');

const ROOT = path.resolve(__dirname, '..');
const FONTS = path.join(ROOT, 'fonts');
const C = 240;
const ORANGE = '#ff6a13', ORANGE_SOFT = '#ff9a52', WHITE = '#efe9e2', GREY = '#6f6962', TRACK = '#2a2622';
const GOLD = '#d9b36c', GOLD_SOFT = '#f1dba8';

const rad = d => (d - 90) * Math.PI / 180;
const pt = (r, deg) => [C + r * Math.cos(rad(deg)), C + r * Math.sin(rad(deg))];
const f = n => n.toFixed(2);
function arc(r, a0, a1) {
  const [x0, y0] = pt(r, a0), [x1, y1] = pt(r, a1);
  return `M${f(x0)} ${f(y0)}A${r} ${r} 0 ${((a1 - a0 + 360) % 360) > 180 ? 1 : 0} 1 ${f(x1)} ${f(y1)}`;
}
const fontFace = `
@font-face{font-family:Ox;font-weight:400;src:url("file://${FONTS}/oxanium_regular.ttf")}
@font-face{font-family:Ox;font-weight:600;src:url("file://${FONTS}/oxanium_semibold.ttf")}
@font-face{font-family:Ox;font-weight:700;src:url("file://${FONTS}/oxanium_bold.ttf")}
@font-face{font-family:Corm;font-weight:600;src:url("file://${FONTS}/cormorant_garamond_semibold.ttf")}`;

/* ---------------- Adventurer ---------------- */
function ring24() {
  let s = '';
  for (let i = 0; i < 96; i++) {
    const a = i * 3.75, hour = i % 4 === 0, three = i % 12 === 0;
    const [x0, y0] = pt(229, a), [x1, y1] = pt(three ? 206 : hour ? 214 : 222, a);
    s += `<line x1="${f(x0)}" y1="${f(y0)}" x2="${f(x1)}" y2="${f(y1)}" stroke="${three ? ORANGE : hour ? '#a59c92' : GREY}" stroke-width="${three ? 4 : hour ? 2.5 : 1.5}"/>`;
  }
  for (let h = 0; h < 24; h += 3) {
    const a = h * 15, [x, y] = pt(190, a);
    s += `<text x="${f(x)}" y="${f(y)}" transform="rotate(${a} ${f(x)} ${f(y)})" text-anchor="middle" dominant-baseline="central"
      font-family="Ox" font-weight="600" font-size="17" fill="${h % 6 === 0 ? ORANGE : WHITE}">${String(h).padStart(2, '0')}</text>`;
  }
  return s;
}
function adventurerPreview() {
  // Sample state matching PREVIEW_TIME 10:08:32 in watchface.xml.
  const hours = 10 + 8 / 60, hr = 76, stepsFrac = 0.62;
  let s = `<rect width="480" height="480" fill="#000"/>`;
  s += `<g transform="rotate(${-hours * 15} 240 240)">${ring24()}</g>`;
  s += `<rect x="233" y="8" width="14" height="14" fill="${ORANGE}" transform="rotate(45 240 15)"/>`;
  s += `<path d="${arc(165, 215, 325)}" stroke="${TRACK}" stroke-width="10" fill="none" stroke-linecap="round"/>`;
  s += `<path d="${arc(165, 325 - 110 * (hr - 40) / 140, 325)}" stroke="${ORANGE}" stroke-width="10" fill="none" stroke-linecap="round"/>`;
  s += `<path d="${arc(165, 35, 145)}" stroke="${TRACK}" stroke-width="10" fill="none" stroke-linecap="round"/>`;
  s += `<path d="${arc(165, 35, 35 + 110 * stepsFrac)}" stroke="${ORANGE_SOFT}" stroke-width="10" fill="none" stroke-linecap="round"/>`;
  const t = (x, y, size, weight, fill, txt, extra = '') =>
    `<text x="${x}" y="${y}" text-anchor="middle" font-family="Ox" font-weight="${weight}" font-size="${size}" fill="${fill}" ${extra}>${txt}</text>`;
  s += t(98, 250, 22, 600, WHITE, hr) + t(98, 272, 12, 400, ORANGE, 'BPM', 'letter-spacing="1"');
  s += t(382, 250, 20, 600, WHITE, '6200') + t(382, 272, 12, 400, ORANGE_SOFT, 'STEPS', 'letter-spacing="1"');
  s += t(240, 162, 18, 600, ORANGE, 'SUN 29 NOV', 'letter-spacing="2"');
  s += t(240, 262, 92, 700, WHITE, '10:08', 'letter-spacing="-2"');
  s += t(240, 298, 24, 600, ORANGE, '32');
  s += `<line x1="150" y1="318" x2="330" y2="318" stroke="${TRACK}" stroke-width="2"/>`;
  [['6:20', 'SUNRISE', 170], ['24°', 'WEATHER', 240], ['612m', 'ALT', 310]].forEach(([v, l, x]) => {
    s += t(x, 346, 17, 400, WHITE, v) + t(x, 364, 11, 400, GREY, l, 'letter-spacing="1"');
  });
  s += `<rect x="219" y="385" width="38" height="14" rx="3" fill="none" stroke="${GREY}" stroke-width="2"/>`;
  s += `<rect x="257" y="389" width="3" height="6" fill="${GREY}"/>`;
  s += `<rect x="222" y="388" width="${32 * 0.78}" height="8" rx="1" fill="${ORANGE}"/>`;
  s += t(240, 420, 12, 400, GREY, '78');
  s += `<path d="${arc(236, 0, 32 * 6)}" stroke="${ORANGE}" stroke-width="3" fill="none"/>`;
  return s;
}

/* ---------------- Titanium ---------------- */
function subdial(cx, cy, label) {
  let s = `<circle cx="${cx}" cy="${cy}" r="46" fill="#0d0c0b" stroke="${TRACK}" stroke-width="2"/>`;
  for (let i = 0; i < 20; i++) {
    const a = i * 18 * Math.PI / 180, r0 = i % 5 ? 40 : 36;
    s += `<line x1="${f(cx + 44 * Math.sin(a))}" y1="${f(cy - 44 * Math.cos(a))}" x2="${f(cx + r0 * Math.sin(a))}" y2="${f(cy - r0 * Math.cos(a))}" stroke="${i % 5 ? GREY : WHITE}" stroke-width="${i % 5 ? 1 : 2}"/>`;
  }
  s += `<text x="${cx}" y="${cy + 26}" text-anchor="middle" font-family="Ox" font-size="10" letter-spacing="2" fill="${GREY}">${label}</text>`;
  return s;
}
function titaniumDial() {
  let s = `<defs><radialGradient id="sun" cx="50%" cy="45%" r="60%"><stop offset="0" stop-color="#1c1916"/><stop offset="1" stop-color="#000"/></radialGradient></defs>`;
  s += `<circle cx="240" cy="240" r="240" fill="url(#sun)"/>`;
  for (let i = 0; i < 60; i++) {
    if (i % 5 === 0) continue;
    const [x0, y0] = pt(226, i * 6), [x1, y1] = pt(216, i * 6);
    s += `<line x1="${f(x0)}" y1="${f(y0)}" x2="${f(x1)}" y2="${f(y1)}" stroke="${GREY}" stroke-width="1.5"/>`;
  }
  for (let i = 0; i < 12; i++) {
    const a = i * 30;
    if (i === 0) {
      [-1.2, 1.2].forEach(o => { const [x0, y0] = pt(224, a + o), [x1, y1] = pt(180, a + o);
        s += `<line x1="${f(x0)}" y1="${f(y0)}" x2="${f(x1)}" y2="${f(y1)}" stroke="${GOLD}" stroke-width="7" stroke-linecap="round"/>`; });
      continue;
    }
    if (i === 3) continue; // date window
    const [x0, y0] = pt(224, a), [x1, y1] = pt(188, a);
    s += `<line x1="${f(x0)}" y1="${f(y0)}" x2="${f(x1)}" y2="${f(y1)}" stroke="${WHITE}" stroke-width="8" stroke-linecap="round"/>`;
    s += `<line x1="${f(x0)}" y1="${f(y0)}" x2="${f(x1)}" y2="${f(y1)}" stroke="#000" stroke-width="2" stroke-linecap="round" opacity=".5"/>`;
  }
  s += `<text x="240" y="142" text-anchor="middle" font-family="Corm" font-weight="600" font-size="22" letter-spacing="6" fill="${WHITE}">ULTRA</text>`;
  s += `<text x="240" y="160" text-anchor="middle" font-family="Corm" font-weight="600" font-size="12" letter-spacing="4" fill="${GOLD}">TITANIUM · 10 ATM</text>`;
  s += `<rect x="362" y="226" width="46" height="28" rx="3" fill="#0d0c0b" stroke="${GOLD}" stroke-width="1.5"/>`;
  s += subdial(160, 300, 'STEPS') + subdial(320, 300, 'BPM');
  return s;
}
// Hands are drawn pointing to 12 in the 480 frame, then cropped to their box (see watchface.xml).
const HANDS = {
  ti_hour: { box: [228, 120, 24, 148], svg: `<path d="M240 262 L231 240 L240 126 L249 240 Z" fill="${WHITE}"/><path d="M240 262 L240 126 L249 240 Z" fill="#9a948d"/>` },
  ti_minute: { box: [228, 44, 24, 228], svg: `<path d="M240 266 L233 240 L240 50 L247 240 Z" fill="${WHITE}"/><path d="M240 266 L240 50 L247 240 Z" fill="#9a948d"/>` },
  ti_second: { box: [230, 30, 20, 274], svg: `<line x1="240" y1="300" x2="240" y2="36" stroke="${GOLD}" stroke-width="2"/><circle cx="240" cy="288" r="7" fill="${GOLD}"/>` },
};
function titaniumPreview() {
  const rot = (a, svg) => `<g transform="rotate(${a} 240 240)">${svg}</g>`;
  let s = titaniumDial();
  s += `<text x="385" y="247" text-anchor="middle" font-family="Ox" font-weight="600" font-size="18" fill="${WHITE}">29</text>`;
  s += `<text x="160" y="290" text-anchor="middle" font-family="Ox" font-size="12" fill="${WHITE}">6200</text>`;
  s += `<text x="320" y="290" text-anchor="middle" font-family="Ox" font-size="12" fill="${WHITE}">76</text>`;
  s += `<line x1="160" y1="306" x2="160" y2="262" stroke="${GOLD}" stroke-width="2.5" stroke-linecap="round" transform="rotate(223 160 300)"/>`;
  s += `<line x1="320" y1="306" x2="320" y2="262" stroke="${GOLD}" stroke-width="2.5" stroke-linecap="round" transform="rotate(137 320 300)"/>`;
  s += `<circle cx="160" cy="300" r="4" fill="${GOLD}"/><circle cx="320" cy="300" r="4" fill="${GOLD}"/>`;
  s += `<text x="240" y="392" text-anchor="middle" font-family="Ox" font-size="15" fill="${GOLD_SOFT}">24° SUNNY</text>`;
  s += rot(304, HANDS.ti_hour.svg) + rot(51, HANDS.ti_minute.svg) + rot(192, HANDS.ti_second.svg);
  s += `<circle cx="240" cy="240" r="8" fill="${GOLD}"/><circle cx="240" cy="240" r="3" fill="#000"/>`;
  return s;
}

/* ---------------- render ---------------- */
const jobs = [
  ['adventurer', 'adv_ring24', [0, 0, 480, 480], ring24()],
  ['adventurer', 'preview', [0, 0, 480, 480], adventurerPreview(), true],
  ['titanium', 'ti_dial', [0, 0, 480, 480], titaniumDial(), true],
  ['titanium', 'preview', [0, 0, 480, 480], titaniumPreview(), true],
  ...Object.entries(HANDS).map(([k, v]) => ['titanium', k, v.box, v.svg]),
];

(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage({ deviceScaleFactor: 1 });
  for (const [face, name, [x, y, w, h], body, round] of jobs) {
    const clip = round ? `<clipPath id="c"><circle cx="240" cy="240" r="240"/></clipPath>` : '';
    const html = `<!doctype html><style>${fontFace}html,body{margin:0;background:transparent}</style>
      <svg xmlns="http://www.w3.org/2000/svg" width="${w}" height="${h}" viewBox="${x} ${y} ${w} ${h}">${clip}
      <g ${round ? 'clip-path="url(#c)"' : ''}>${body}</g></svg>`;
    const tmp = path.join(ROOT, 'tools', `.render-${name}.html`);
    fs.writeFileSync(tmp, html);
    await page.setViewportSize({ width: w, height: h });
    await page.goto('file://' + tmp);
    await page.evaluate(() => document.fonts.ready);
    const out = path.join(ROOT, face, 'res', 'drawable-nodpi', `${name}.png`);
    fs.mkdirSync(path.dirname(out), { recursive: true });
    await page.screenshot({ path: out, omitBackground: true, clip: { x: 0, y: 0, width: w, height: h } });
    fs.unlinkSync(tmp);
    console.log('wrote', path.relative(ROOT, out));
  }
  await browser.close();
})();
