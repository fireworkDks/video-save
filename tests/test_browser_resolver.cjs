"use strict";

const assert = require("node:assert/strict");
const vm = require("node:vm");
const {readPlayerData} = require("../tools/browser-resolver.cjs");
const videoId = "7696128823116596465";
const mediaUrl = `https://v11-weba.douyinvod.com/video.mp4?__vid=${videoId}`;

function run(url, hostname = "www.douyin.com", pathname = `/video/${videoId}`, count = 1) {
  return vm.runInNewContext(`(${readPlayerData.toString()})("${videoId}")`, {
    URL, location: {hostname, pathname, href: `https://${hostname}${pathname}`},
    document: {
      title: "页面标题",
      querySelector: () => ({textContent: "视频标题"}),
      querySelectorAll: selector => selector === "video" ? Array.from({length: count}, () => ({
        currentSrc: url, duration: 54.45, getAttribute: () => null, querySelectorAll: () => [],
      })) : [
        {textContent: "我的", getAttribute: () => "/user/self"},
        {textContent: "@提及用户", getAttribute: () => "/user/MS4wAnotherUser"},
        {textContent: "视频作者", getAttribute: () => "/user/MS4wAuthor"},
      ],
    },
  });
}

assert.equal(run(mediaUrl).video_id, videoId);
assert.equal(run(mediaUrl).author, "视频作者");
assert.equal(run(mediaUrl).duration, 54.45);
assert.equal(run(mediaUrl).urls[0], mediaUrl);
assert.equal(run(mediaUrl, "evil.example"), null);
assert.equal(run(mediaUrl, "www.douyin.com", "/video/7999999999999999999"), null);
assert.equal(run(mediaUrl.replace(videoId, "7999999999999999999")), null);
assert.equal(run("https://v.douyinvod.com/video.mp4"), null);
assert.equal(run(`https://evil.example/video.mp4?__vid=${videoId}`), null);
assert.equal(run("blob:test"), null);
assert.equal(run(mediaUrl, "www.douyin.com", `/video/${videoId}`, 2), null);
console.log("Auto browser resolver: 11 assertions passed");
