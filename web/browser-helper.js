(() => {
  const host = location.hostname.toLowerCase();
  const match = location.pathname.match(/^\/(?:share\/)?video\/(\d{15,22})(?:\/|$)/);
  if (!(host === "douyin.com" || host.endsWith(".douyin.com") || host === "iesdouyin.com" || host.endsWith(".iesdouyin.com")) || !match) {
    alert("请先打开对应的抖音单个视频页面，再运行此书签。");
    return;
  }
  const videoId = match[1];
  const players = Array.from(document.querySelectorAll("video"));
  const candidates = players.map(player => {
    const urls = [player.currentSrc, player.getAttribute("src"), ...Array.from(player.querySelectorAll("source")).map(source => source.src)];
    const media = Array.from(new Set(urls.filter(Boolean))).filter(value => {
      try {
        const url = new URL(value, location.href);
        const linkedId = url.searchParams.get("__vid");
        return url.protocol === "https:" && (url.hostname.endsWith(".douyinvod.com") || url.hostname === "douyinvod.com") && (!linkedId || linkedId === videoId);
      } catch { return false; }
    });
    return {player, urls: media};
  }).filter(candidate => candidate.urls.length && Number.isFinite(candidate.player.duration));
  const tagged = candidates.filter(candidate => candidate.urls.some(value => new URL(value, location.href).searchParams.get("__vid") === videoId));
  const selected = tagged.length === 1 ? tagged[0] : candidates.length === 1 ? candidates[0] : null;
  if (!selected) {
    alert("没有找到唯一的可下载播放地址。请先正常播放该视频，再运行书签；若提示登录或验证码，请自行按平台要求处理。本脚本不绕过权限。");
    return;
  }
  const heading = document.querySelector("h1");
  const info = {
    kind: "douyin-browser-video-v1", video_id: videoId,
    title: (heading?.textContent || document.title.replace(/\s*-\s*抖音$/, "")).trim().slice(0, 500),
    author: "浏览器辅助", duration: selected.player.duration, urls: selected.urls.slice(0, 6),
  };
  prompt("复制下方完整内容，回到本机下载工具，在“浏览器辅助数据”中粘贴并导入。仅包含公开视频地址和标题，不包含账号 Cookie。", JSON.stringify(info));
})();
