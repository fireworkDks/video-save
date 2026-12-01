"use strict";

const fs = require("node:fs");
const path = require("node:path");

function browserOptions() {
  const executable = process.env.DOUYIN_BROWSER_PATH;
  if (executable) {
    if (!fs.existsSync(executable)) throw new Error("配置的浏览器程序不存在。请检查 DOUYIN_BROWSER_PATH。");
    return {executablePath: executable};
  }
  if (process.platform === "win32") {
    for (const base of [process.env["PROGRAMFILES(X86)"], process.env.PROGRAMFILES, process.env.LOCALAPPDATA]) {
      if (!base) continue;
      for (const relative of ["Microsoft/Edge/Application/msedge.exe", "Google/Chrome/Application/chrome.exe"]) {
        const candidate = path.join(base, relative);
        if (fs.existsSync(candidate)) return {executablePath: candidate};
      }
    }
  }
  for (const candidate of ["/data/data/com.termux/files/usr/bin/chromium", "/usr/bin/chromium", "/usr/bin/chromium-browser", "/usr/bin/google-chrome"]) {
    if (fs.existsSync(candidate)) return {executablePath: candidate};
  }
  throw new Error("未找到浏览器引擎。Windows 请安装 Edge/Chrome；Termux 请安装 chromium。");
}

function readPlayerData(expectedId) {
  const match = location.pathname.match(/^\/video\/(\d{15,22})(?:\/|$)/);
  if (location.hostname !== "www.douyin.com" || !match || match[1] !== expectedId) return null;
  const candidates = Array.from(document.querySelectorAll("video")).map(player => {
    const rawUrls = [player.currentSrc, player.getAttribute("src"), ...Array.from(player.querySelectorAll("source")).map(source => source.src)];
    const urls = Array.from(new Set(rawUrls.filter(Boolean))).filter(value => {
      try {
        const url = new URL(value, location.href);
        return url.protocol === "https:" && url.hostname.endsWith(".douyinvod.com") && url.searchParams.get("__vid") === expectedId;
      } catch { return false; }
    });
    return {player, urls};
  }).filter(candidate => candidate.urls.length && Number.isFinite(candidate.player.duration) && candidate.player.duration > 0);
  if (candidates.length !== 1) return null;
  const selected = candidates[0];
  const heading = document.querySelector("h1");
  const author = Array.from(document.querySelectorAll('a[href*="/user/"]')).find(anchor => {
    const href = anchor.getAttribute("href") || "";
    return /\/user\/MS4w/.test(href) && anchor.textContent.trim() && !anchor.textContent.trim().startsWith("@");
  });
  return {
    kind: "douyin-browser-video-v1", video_id: expectedId,
    title: (heading?.textContent || document.title.replace(/\s*-\s*抖音$/, "")).trim().slice(0, 500),
    author: author?.textContent.trim().slice(0, 100) || "抖音作者",
    duration: selected.player.duration, urls: selected.urls.slice(0, 6),
  };
}

async function resolveVideo(videoId) {
  if (!/^\d{15,22}$/.test(videoId || "")) throw new Error("视频编号无效。");
  const {chromium} = require("playwright-core");
  const browser = await chromium.launch({
    ...browserOptions(), headless: true, timeout: 20000,
    args: ["--autoplay-policy=no-user-gesture-required", "--mute-audio"],
  });
  try {
    const context = await browser.newContext({locale: "zh-CN", viewport: {width: 1280, height: 900}, serviceWorkers: "block"});
    const domains = ["douyin.com", "iesdouyin.com", "douyinvod.com", "douyinpic.com", "douyinstatic.com", "bytecdn.com", "bytecdn.cn", "byteimg.com", "bytegoofy.com", "bytetos.com", "bytescm.com", "zijieapi.com", "bytedance.com", "bytedanceapi.com", "snssdk.com", "ibytedtos.com", "byteeffecttos.com", "bytegecko.com"];
    await context.route("**/*", async route => {
      const url = new URL(route.request().url());
      const allowed = url.protocol === "https:" && !url.username && !url.password && (!url.port || url.port === "443") && domains.some(domain => url.hostname === domain || url.hostname.endsWith("." + domain));
      if (allowed) await route.continue();
      else await route.abort();
    });
    const page = await context.newPage();
    await page.goto(`https://www.douyin.com/video/${videoId}`, {waitUntil: "domcontentloaded", timeout: 30000});
    const result = await page.waitForFunction(readPlayerData, videoId, {timeout: 30000, polling: 500});
    return await result.jsonValue();
  } finally {
    await browser.close();
  }
}

if (require.main === module) {
  resolveVideo(process.argv[2]).then(
    video => process.stdout.write(JSON.stringify({video})),
    error => {
      const message = /timeout/i.test(error.message)
        ? "浏览器加载超时，可能需要登录/验证或平台未提供可播放视频；未绕过平台权限。"
        : error.code === "MODULE_NOT_FOUND"
          ? "浏览器依赖未安装，请在项目目录运行 npm install。"
          : error.message.startsWith("配置") || error.message.startsWith("未找到") || error.message === "视频编号无效。"
            ? error.message : "浏览器引擎启动或加载失败，请检查浏览器安装与网络。";
      process.stdout.write(JSON.stringify({error: message}));
      process.exitCode = 1;
    },
  );
}

module.exports = {readPlayerData, browserOptions, resolveVideo};
