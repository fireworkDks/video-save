const assert = require("node:assert/strict");
const fs = require("node:fs");
const vm = require("node:vm");
const path = require("node:path");

const source = fs.readFileSync(path.join(__dirname, "../web/browser-helper.js"), "utf8");
const videoId = "7696128823116596465";
const url = `https://v11-weba.douyinvod.com/video.mp4?__vid=${videoId}`;

function run(hostname, players) {
  const messages = [];
  let result;
  vm.runInNewContext(source, {
    URL, location: {hostname, pathname: `/video/${videoId}`, href: `https://${hostname}/video/${videoId}`},
    document: {
      title: "测试视频 - 抖音",
      querySelector: () => ({textContent: "测试标题"}),
      querySelectorAll: () => players,
    },
    alert: message => messages.push(message),
    prompt: (message, data) => { result = JSON.parse(data); },
  });
  return {messages, result};
}

function player(mediaUrl) {
  return {duration: 54.45, currentSrc: mediaUrl, getAttribute: () => null, querySelectorAll: () => []};
}

const success = run("www.douyin.com", [player(url)]);
assert.equal(success.result.video_id, videoId);
assert.equal(success.result.duration, 54.45);
assert.deepEqual(success.result.urls, [url]);
assert.equal(success.result.title, "测试标题");
assert.equal(success.result.cookie, undefined);
assert.equal(run("evil.example", [player(url)]).result, undefined);
assert.equal(run("www.douyin.com", [player("blob:test")]).result, undefined);
assert.equal(run("www.douyin.com", [player("https://evil.example/video.mp4")]).result, undefined);
assert.equal(run("www.douyin.com", [player(url.replace(videoId, "7999999999999999999"))]).result, undefined);
assert.equal(run("www.douyin.com", []).result, undefined);
assert.equal(run("www.douyin.com", [player("https://v.douyinvod.com/a.mp4"), player("https://v.douyinvod.com/b.mp4")]).result, undefined);
assert.ok(run("www.douyin.com", []).messages.length);
console.log("Browser helper: 11 assertions passed");
