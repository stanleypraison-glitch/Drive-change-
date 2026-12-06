// Render promo.html to frames with headless Chromium.
//   node render.js stills 2.5 6 10          -> out/still_<t>.png
//   node render.js frames [fps] [workers]   -> out/frames/f_00000.jpg ...
const { chromium } = require('playwright');
const path = require('path');
const fs = require('fs');

const OUT = process.env.OUT || path.join(__dirname, 'out');
const url = 'file://' + path.join(__dirname, 'promo.html') + '?render';

async function openPage(browser) {
  const page = await browser.newPage({ viewport: { width: 1920, height: 1080 }, deviceScaleFactor: 1 });
  await page.goto(url, { waitUntil: 'load' });
  // touch every scene once so all font subsets / images are requested, then wait
  for (const t of [1, 5, 9, 14, 19, 23, 27, 31, 36]) await page.evaluate(t => seek(t), t);
  await page.evaluate(() => document.fonts.ready);
  await page.waitForTimeout(300);
  return page;
}

(async () => {
  const [mode, ...rest] = process.argv.slice(2);
  fs.mkdirSync(OUT, { recursive: true });
  const browser = await chromium.launch();
  if (mode === 'stills') {
    const page = await openPage(browser);
    for (const t of rest.map(Number)) {
      await page.evaluate(t => seek(t), t);
      await page.screenshot({ path: path.join(OUT, `still_${t.toFixed(2)}.png`) });
    }
  } else if (mode === 'frames') {
    const fps = +(rest[0] || 30), workers = +(rest[1] || 4);
    const dur = 40, total = Math.round(dur * fps);
    const dir = path.join(OUT, 'frames');
    fs.mkdirSync(dir, { recursive: true });
    let next = 0, done = 0;
    const t0 = Date.now();
    await Promise.all(Array.from({ length: workers }, async () => {
      const page = await openPage(browser);
      while (next < total) {
        const i = next++;
        await page.evaluate(t => seek(t), i / fps);
        await page.screenshot({ path: path.join(dir, `f_${String(i).padStart(5, '0')}.jpg`), type: 'jpeg', quality: 94 });
        if (++done % 100 === 0) console.log(`${done}/${total} frames  ${((Date.now() - t0) / 1000).toFixed(0)}s`);
      }
    }));
  }
  await browser.close();
})();
