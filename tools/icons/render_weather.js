// Draws the still weather SVGs (written by build_icons.py) as 192 px PNGs with a clear background.
//   node tools/icons/render_weather.js tools/icons/weather OUT_DIR
// then: python3 -I tools/icons/webp.py OUT_DIR app/src/main/res/drawable-nodpi
const {chromium} = require('playwright');
const fs = require('fs'), path = require('path');
(async () => {
  const [src, out] = process.argv.slice(2);
  fs.mkdirSync(out, {recursive: true});
  const b = await chromium.launch();
  const p = await b.newPage({viewport: {width: 192, height: 192}, deviceScaleFactor: 1});
  for (const f of fs.readdirSync(src).filter(f => f.endsWith('.svg'))) {
    const svg = fs.readFileSync(path.join(src, f), 'utf8').replace('<svg ', '<svg width="192" height="192" ');
    await p.setContent(`<html><body style="margin:0;background:transparent">${svg}</body></html>`);
    await p.screenshot({path: path.join(out, f.replace('.svg', '.png')), omitBackground: true, clip: {x: 0, y: 0, width: 192, height: 192}});
  }
  await b.close();
})();
