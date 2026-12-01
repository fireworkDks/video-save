"use strict";

const elements = Object.fromEntries([
  "share", "paste", "clear", "parse", "result", "status-tag", "video-info", "video-title",
  "video-meta", "message", "progress-wrap", "progress", "progress-text", "filename",
  "download", "cancel", "save", "next", "notice", "output-dir",
  "browser-help", "helper-code", "copy-helper", "official-video", "browser-data", "import-browser",
  "output-path", "save-path", "path-message",
].map((name) => [name, document.getElementById(name)]));
const token = document.querySelector('meta[name="local-token"]').content;
const activeStates = new Set(["parsing", "downloading", "cancelling"]);
let currentJob = null;
let pendingRequest = false;
let pollTimer = null;
let outputPathDirty = false;
let outputPathLoaded = false;

function updateOutputPath(directory) {
  elements["output-dir"].textContent = directory;
  if (!outputPathDirty) elements["output-path"].value = directory;
  outputPathLoaded = true;
}

function notice(message = "") {
  elements.notice.textContent = message;
  elements.notice.hidden = !message;
}

function bytes(value) {
  if (value < 1024 * 1024) return `${(value / 1024).toFixed(1)} KB`;
  return `${(value / 1024 / 1024).toFixed(1)} MB`;
}

function render(job) {
  currentJob = job;
  const busy = Boolean(job && activeStates.has(job.status));
  elements.parse.disabled = busy || pendingRequest;
  elements.share.disabled = busy || pendingRequest;
  elements.paste.disabled = busy || pendingRequest;
  elements.clear.disabled = busy || pendingRequest;
  elements["output-path"].disabled = busy || pendingRequest || !outputPathLoaded;
  elements["save-path"].disabled = busy || pendingRequest || !outputPathLoaded;
  elements.result.hidden = !job;
  if (!job) return;
  elements.result.dataset.state = job.status;
  elements["status-tag"].textContent = {
    parsing: "正在识别", ready: "02 / 保存", downloading: "正在下载",
    cancelling: "正在取消", cancelled: "已取消", done: "保存完成", error: "暂未成功",
  }[job.status] || "视频任务";
  elements.message.textContent = job.message;
  elements["browser-help"].hidden = !(job.status === "error" && job.browser_url);
  if (job.browser_url) elements["official-video"].href = job.browser_url;
  elements["import-browser"].disabled = pendingRequest;
  elements["video-info"].hidden = !job.video;
  if (job.video) {
    elements["video-title"].textContent = job.video.title;
    const seconds = Math.round(job.video.duration || 0);
    const duration = seconds ? ` · ${Math.floor(seconds / 60)}分${seconds % 60}秒` : "";
    elements["video-meta"].textContent = `作者：${job.video.author}${duration} · ${job.video.video_id}`;
  }
  elements.download.hidden = job.status !== "ready";
  elements.download.disabled = pendingRequest;
  elements.cancel.hidden = !busy;
  elements.cancel.disabled = pendingRequest || job.status === "cancelling";
  elements.next.hidden = busy || job.status === "ready";
  elements.save.hidden = job.status !== "done";
  elements.filename.hidden = job.status !== "done";
  if (job.status === "done") {
    elements.save.href = job.file_url;
    elements.save.download = job.filename;
    elements.filename.textContent = `已保存：${job.file_path || job.filename}`;
  } else {
    elements.save.removeAttribute("href");
  }
  elements["progress-wrap"].hidden = !["downloading", "cancelling"].includes(job.status);
  if (job.total) elements.progress.value = Math.min(100, job.downloaded / job.total * 100);
  else elements.progress.removeAttribute("value");
  elements["progress-text"].textContent = job.total
    ? `${bytes(job.downloaded)} / ${bytes(job.total)} · ${Math.min(100, job.downloaded / job.total * 100).toFixed(0)}%`
    : `${bytes(job.downloaded)} · ${Math.floor(job.elapsed || 0)} 秒`;
}

async function api(path, body) {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 12000);
  try {
    const response = await fetch(path, {
      method: body ? "POST" : "GET",
      headers: body ? { "Content-Type": "application/json", "X-Local-Token": token } : {},
      body: body ? JSON.stringify(body) : undefined,
      signal: controller.signal,
      cache: "no-store",
    });
    const result = await response.json();
    if (!response.ok) throw new Error(result.error || "请求失败，请刷新页面重试。");
    return result;
  } finally {
    clearTimeout(timeout);
  }
}

function schedulePoll(delay = 900) {
  clearTimeout(pollTimer);
  pollTimer = setTimeout(poll, delay);
}

async function poll() {
  if (pendingRequest) {
    schedulePoll();
    return;
  }
  const expectedId = currentJob?.id;
  try {
    const query = expectedId ? `?id=${encodeURIComponent(expectedId)}` : "";
    const result = await api(`/api/status${query}`);
    if (pendingRequest || (currentJob?.id !== expectedId)) return;
    updateOutputPath(result.output_dir);
    notice();
    render(result.job);
    if (result.job && activeStates.has(result.job.status)) schedulePoll();
  } catch {
    notice("暂时无法连接本机服务。请确认 Termux（或电脑终端）仍在运行；恢复后会自动重连。");
    schedulePoll(3000);
  }
}

async function action(path, body) {
  if (pendingRequest) return;
  pendingRequest = true;
  clearTimeout(pollTimer);
  notice();
  render(currentJob);
  try {
    const result = await api(path, body);
    render(result.job);
  } catch (error) {
    notice(error.name === "AbortError" ? "本机服务响应超时，正在重新连接；请勿重复提交。" : error.message);
  } finally {
    pendingRequest = false;
    render(currentJob);
    schedulePoll();
  }
}

elements.parse.addEventListener("click", () => {
  const text = elements.share.value.trim();
  if (!text) {
    notice("请先粘贴抖音分享内容。");
    elements.share.focus();
    return;
  }
  action("/api/parse", { text });
});
elements.download.addEventListener("click", () => action("/api/download", { id: currentJob.id }));
elements.cancel.addEventListener("click", () => action("/api/cancel", { id: currentJob.id }));
elements["output-path"].addEventListener("input", () => { outputPathDirty = true; });
elements["save-path"].addEventListener("click", async () => {
  if (pendingRequest) return;
  pendingRequest = true;
  clearTimeout(pollTimer);
  render(currentJob);
  const message = elements["path-message"];
  message.textContent = "正在检查文件夹写入权限…";
  message.dataset.error = "false";
  try {
    const result = await api("/api/settings", { output_dir: elements["output-path"].value });
    outputPathDirty = false;
    updateOutputPath(result.output_dir);
    message.textContent = result.message;
  } catch (error) {
    message.dataset.error = "true";
    message.textContent = error.name === "AbortError" ? "保存请求超时，请刷新页面核对当前路径。" : error.message;
  } finally {
    pendingRequest = false;
    render(currentJob);
    schedulePoll();
  }
});
elements["import-browser"].addEventListener("click", () => {
  action("/api/browser-import", { id: currentJob.id, data: elements["browser-data"].value.trim() });
});
elements["copy-helper"].addEventListener("click", async () => {
  try {
    await navigator.clipboard.writeText(elements["helper-code"].value);
    notice("书签代码已复制，请将它粘贴为新书签的网址。");
  } catch {
    elements["helper-code"].focus();
    elements["helper-code"].select();
    notice("浏览器未允许自动复制，请长按代码框，全选后复制。");
  }
});
elements.paste.addEventListener("click", async () => {
  try {
    if (!navigator.clipboard?.readText) throw new Error("Clipboard unavailable");
    elements.share.value = (await navigator.clipboard.readText()).slice(0, 12000);
    notice();
  } catch {
    notice("浏览器未允许读取剪贴板。请长按输入框，选择“粘贴”。");
  }
  elements.share.focus();
});
elements.clear.addEventListener("click", () => {
  elements.share.value = "";
  notice();
  elements.share.focus();
});
elements.next.addEventListener("click", () => {
  clearTimeout(pollTimer);
  render(null);
  elements.share.value = "";
  notice();
  elements.share.focus();
  window.scrollTo({ top: 0, behavior: "auto" });
});
document.addEventListener("visibilitychange", () => {
  if (!document.hidden && !pendingRequest && currentJob && activeStates.has(currentJob.status)) schedulePoll(0);
});
fetch("/browser-helper.js", { cache: "no-store" })
  .then(response => {
    if (!response.ok) throw new Error("Helper unavailable");
    return response.text();
  })
  .then(source => { elements["helper-code"].value = `javascript:${encodeURIComponent(source)}`; })
  .catch(() => { elements["copy-helper"].disabled = true; });
poll();
