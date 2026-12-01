"use strict";

const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");
const source = fs.readFileSync(path.join(__dirname, "../android/res/raw/player.js"), "utf8");
const videoId = "7696128823116596465";
const script = source.replace("__EXPECTED_ID__", JSON.stringify(videoId));
const mediaUrl = `https://v11-weba.douyinvod.com/test.mp4?__vid=${videoId}`;

function run(url, pathname = `/video/${videoId}`, hostname = "www.douyin.com", count = 1, data, duration = 54.45, scripts = [], body = "", resources = [], props) {
  return vm.runInNewContext(script, {
    URL, location: {hostname, pathname, href: `https://${hostname}${pathname}`},
    window: {_ROUTER_DATA: data},
    performance: {getEntriesByType: () => resources.map(name => ({name}))},
    document: {
      title: "fallback title", body: {innerText: body}, querySelector: () => ({innerText: "原生应用测试视频"}),
      querySelectorAll: selector => selector === "video" ? Array.from({length: count}, () => ({
        currentSrc: url, duration, getAttribute: () => null, querySelectorAll: () => [],
        __reactProps$test: props,
      })) : scripts.map(textContent => ({textContent})),
    },
  });
}

assert.equal(run(mediaUrl).video_id, videoId);
assert.equal(run(mediaUrl).title, "原生应用测试视频");
assert.equal(run(mediaUrl).duration, 54.45);
assert.equal(run(mediaUrl).urls[0], mediaUrl);
assert.equal(run(mediaUrl, `/video/${videoId}9`).state, "page");
assert.equal(run(mediaUrl, `/video/${videoId}`, "evil.example").state, "page");
assert.equal(run(mediaUrl.replace(videoId, "7999999999999999999")).video_id, undefined);
assert.equal(run("https://evil.example/test.mp4").video_id, undefined);
assert.equal(run("blob:video").video_id, undefined);
assert.equal(run(mediaUrl, `/video/${videoId}`, "www.douyin.com", 2).urls.length, 1);
assert.equal(run(mediaUrl, `/video/${videoId}`, "www.douyin.com", 0).video_id, undefined);
const unmarked = "https://v11-weba.douyinvod.com/test.mp4";
function payload(id = videoId, url = unmarked) {
  return {loaderData: {item: {aweme_id: id, desc: "数据标题", video: {duration: 54450, play_addr: {url_list: [url]}}}}};
}
function fromData(data, scripts = [], body = "") {
  return run("blob:video", `/video/${videoId}`, "www.douyin.com", 1, data, NaN, scripts, body);
}
assert.equal(run(mediaUrl, `/video/${videoId}`, "www.douyin.com", 1, undefined, NaN).video_id, videoId);
assert.equal(run(unmarked).video_id, undefined);
assert.equal(fromData(payload()).urls[0], unmarked);
assert.equal(fromData(payload()).title, "数据标题");
assert.equal(fromData(payload()).duration, 54.45);
assert.equal(fromData(payload("7687061602961967750")).video_id, undefined);
assert.equal(fromData(payload(videoId, "https://evil.example/test.mp4")).video_id, undefined);
assert.equal(fromData(payload(videoId, mediaUrl.replace(videoId, "7687061602961967750"))).video_id, undefined);
assert.equal(fromData(undefined, [encodeURIComponent(JSON.stringify(payload()))]).video_id, videoId);
assert.equal(fromData(undefined, [JSON.stringify(payload())]).video_id, videoId);
assert.equal(fromData(undefined, ["{broken"]).state, "media");
assert.equal(fromData(undefined, [], "请完成安全验证").state, "verification");
assert.equal(run(`https://evil@v11-weba.douyinvod.com/video?__vid=${videoId}`).video_id, undefined);
assert.equal(run(`https://v11-weba.douyinvod.com:444/video?__vid=${videoId}`).video_id, undefined);
const cyclic = {};
cyclic.self = cyclic;
assert.equal(fromData(cyclic).state, "media");
assert.equal(fromData(payload()).video_id, videoId);
assert.equal(fromData(payload("7687061602961967750")).video_id, undefined);
assert.equal(run(mediaUrl).video_id, videoId);
assert.equal(run("blob:test", `/video/${videoId}`, "www.douyin.com", 1, undefined, 1, [], "", [mediaUrl]).urls[0], mediaUrl);
assert.equal(run("blob:test", `/video/${videoId}`, "www.douyin.com", 1, undefined, 1, [], "", [mediaUrl.replace(videoId, "7687061602961967750")]).video_id, undefined);
assert.equal(run("blob:test", `/video/${videoId}`, "www.douyin.com", 1, undefined, 1, [], "", [], payload()).video_id, videoId);
const high = "https://v11-weba.douyinvod.com/high.mp4";
const low = "https://v11-weba.douyinvod.com/low.mp4";
const ranked = payload();
ranked.loaderData.item.video.play_addr = {width: 640, height: 360, url_list: [low]};
ranked.loaderData.item.video.bit_rate = [
  {bit_rate: 1000000, play_addr: {width: 1280, height: 720, url_list: [unmarked]}},
  {bit_rate: 3000000, play_addr: {width: 1920, height: 1080, url_list: [high]}},
];
assert.equal(fromData(ranked).urls[0], high);
assert.equal(fromData(ranked).urls[2], low);
assert.equal(run(mediaUrl, `/video/${videoId}`, "www.douyin.com", 1, ranked).urls[0], high);
ranked.loaderData.item.aweme_id = "7687061602961967750";
assert.equal(run(mediaUrl, `/video/${videoId}`, "www.douyin.com", 1, ranked).urls[0], mediaUrl);
ranked.loaderData.item.aweme_id = videoId;
ranked.loaderData.item.video.bit_rate[1].play_addr.url_list = ["https://evil.example/high.mp4"];
assert.equal(fromData(ranked).urls[0], unmarked);
console.log("Android extraction: 37 assertions passed (actual packaged script)");
