"use strict";

const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const {chromium} = require("playwright-core");
const {browserOptions} = require("../tools/browser-resolver.cjs");
const script = fs.readFileSync(path.join(__dirname, "../android/res/raw/player.js"), "utf8");
const first = "7696128823116596465";
const second = "7687061602961967750";
const live = process.argv.includes("--live");

async function main() {
  const browser = await chromium.launch({...browserOptions(), headless: true, args: ["--mute-audio"]});
  try {
    const context = await browser.newContext({viewport: {width: 1280, height: 900}, locale: "zh-CN"});
    if (!live) await context.route("**/*", async route => {
      const address = new URL(route.request().url());
      const id = address.pathname.split("/").pop();
      const value = {item: {aweme_id: id, desc: `fixture ${id}`, video: {
        duration: 10000, play_addr: {url_list: [`https://v1.douyinvod.com/${id}.mp4`]},
      }}};
      await route.fulfill({contentType: "text/html", body: id === "failure" ? "<h1>请完成安全验证</h1>" :
        `<h1>fixture</h1><video></video><script id="RENDER_DATA" type="application/json">${encodeURIComponent(JSON.stringify(value))}</script>`});
    });
    for (const id of [first, second, "failure", first]) {
      const page = await context.newPage();
      try {
        if (id === "failure" && live) continue;
        const url = live && id === first ? "https://v.douyin.com/ft5-vBTEPWE/" : `https://www.douyin.com/video/${id}`;
        await page.goto(url, {waitUntil: "domcontentloaded", timeout: 45000});
        if (live && !page.url().startsWith(`https://www.douyin.com/video/${id}`)) {
          await page.goto(`https://www.douyin.com/video/${id}`, {waitUntil: "domcontentloaded", timeout: 45000});
        }
        if (id === "failure") {
          const status = await page.evaluate(script.replace("__EXPECTED_ID__", JSON.stringify(first)));
          assert.equal(status.state, "page");
          console.log("Failure page rejected; next page must recover");
          continue;
        }
        let handle;
        try {
          handle = await page.waitForFunction(expression => {
            const info = (0, eval)(expression);
            return info && info.video_id ? info : false;
          }, script.replace("__EXPECTED_ID__", JSON.stringify(id)), {timeout: 45000});
        } catch (error) {
          console.log("Extraction failure diagnostics:", await page.evaluate(expression => ({
            title: document.title, state: (0, eval)(expression),
            players: Array.from(document.querySelectorAll("video")).map(player => ({
              width: player.clientWidth, height: player.clientHeight, duration: String(player.duration),
              sourceKind: player.currentSrc.startsWith("blob:") ? "blob" : player.currentSrc ? "url" : "empty",
            })),
            scriptCount: document.querySelectorAll('script[type="application/json"], script#RENDER_DATA').length,
            heading: document.querySelector("h1")?.innerText,
            mediaRequests: performance.getEntriesByType("resource").filter(entry => entry.name.includes("douyinvod.com")).slice(-6).map(entry => {
              const address = new URL(entry.name);
              return {host: address.hostname, keys: Array.from(address.searchParams.keys()), marker: address.searchParams.get("__vid"), type: entry.initiatorType};
            }),
            reactAncestors: Array.from(document.querySelectorAll("video")).slice(0, 1).flatMap(player => {
              const keys = [];
              for (let ancestor = player, level = 0; ancestor && level < 10; ancestor = ancestor.parentElement, level++) {
                for (const key of Object.keys(ancestor).filter(key => key.startsWith("__reactProps$"))) {
                  keys.push({level, properties: Object.keys(ancestor[key]), dataKeys: Object.keys(ancestor[key].awemeInfo || ancestor[key].data || {})});
                }
              }
              return keys;
            }),
          }), script.replace("__EXPECTED_ID__", JSON.stringify(id))));
          throw error;
        }
        const info = await handle.jsonValue();
        assert.equal(info.video_id, id);
        assert.ok(info.urls.length > 0);
        if (live) {
          console.log(`Live desktop engine: ${id} extracted ${info.urls.length} matching addresses`);
          const response = await context.request.get(info.urls[0], {headers: {Referer: "https://www.douyin.com/", Range: "bytes=0-1048575"}, timeout: 45000});
          assert.ok(response.status() === 200 || response.status() === 206);
          const bytes = await response.body();
          assert.ok(bytes.length > 1024 && bytes.subarray(0, 64).includes(Buffer.from("ftyp")), "valid MP4 required");
          console.log(`Live desktop engine: ${id} MP4 range verified ${bytes.length} bytes (not full-file or Android verification)`);
          await response.dispose();
        } else console.log(`Browser fixture: ${id} extracted using packaged script`);
      } finally { await page.close(); }
    }
    await context.close();
  } finally { await browser.close(); }
}
main().catch(error => { console.error(error.message.split("Call log:")[0].replace(/https:\/\/\S+/g, "[URL omitted]")); process.exitCode = 1; });
