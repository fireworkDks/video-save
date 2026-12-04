package com.local.douyindownloader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class BatchQueue {
    static final class Item {
        final String link;
        String title = "等待识别";
        String status = "waiting";
        String detail = "排队等待";
        String fileUri;
        String videoId;
        long received;
        long total = -1;
        String location;
        String quality;
        Item(String link) { this.link = link; }
        boolean canRetry() { return status.equals("error") || status.equals("cancelled"); }
    }

    private final List<Item> items = new ArrayList<>();
    private final Set<String> completedIds = new HashSet<>();
    private Item current;
    private boolean running;

    List<Item> items() { return Collections.unmodifiableList(items); }
    boolean running() { return running; }
    Item current() { return current; }

    void start(List<String> links) {
        if (running || current != null) throw new IllegalStateException("已有批量任务在运行。");
        if (links.isEmpty() || links.size() > ShareLinks.LIMIT) throw new IllegalArgumentException("任务数量不正确。");
        items.clear();
        completedIds.clear();
        for (String link : links) items.add(new Item(link));
        current = null;
        running = true;
    }

    Item next() {
        if (!running || current != null) return null;
        for (Item item : items) if (item.status.equals("waiting")) {
            current = item;
            item.status = "parsing";
            item.detail = "正在识别";
            return item;
        }
        running = false;
        return null;
    }

    boolean downloading(String videoId, String title) {
        if (!running || current == null) return false;
        current.videoId = videoId;
        current.title = title;
        if (completedIds.contains(videoId)) {
            finish("skipped", "与本批已成功的视频重复，已跳过", null);
            return false;
        }
        current.status = "downloading";
        current.detail = "正在下载";
        return true;
    }

    void finish(String status, String detail, String fileUri) {
        if (current == null) return;
        current.status = status;
        current.detail = detail;
        current.fileUri = fileUri;
        if (status.equals("done") && current.videoId != null) completedIds.add(current.videoId);
        current = null;
    }

    void stop() {
        running = false;
        for (Item item : items) if (item.status.equals("waiting")) {
            item.status = "cancelled";
            item.detail = "尚未开始，已停止";
        }
    }

    boolean cancelWaiting(Item item) {
        if (!items.contains(item) || !item.status.equals("waiting")) return false;
        item.status = "cancelled";
        item.detail = "用户取消此任务";
        return true;
    }

    boolean removeFinished(Item item) {
        if (item == current || item.status.equals("waiting")) return false;
        return items.remove(item);
    }

    boolean retryFailures() {
        return retry(null);
    }

    boolean hasFailures() {
        for (Item item : items) if (item.canRetry()) return true;
        return false;
    }

    boolean retry(Item selected) {
        if (running || current != null) return false;
        boolean found = false;
        for (Item item : items) if ((selected == null || selected == item) && item.canRetry()) {
            item.status = "waiting";
            item.detail = "等待重新识别";
            item.fileUri = null;
            item.received = 0;
            item.total = -1;
            item.quality = null;
            item.location = null;
            found = true;
        }
        running = found;
        return found;
    }

    void restore(List<Item> saved) {
        items.clear();
        completedIds.clear();
        current = null;
        running = false;
        for (Item item : saved) {
            if (items.size() >= ShareLinks.LIMIT) break;
            if (item.status.equals("parsing") || item.status.equals("downloading") || item.status.equals("waiting")) {
                item.status = "error";
                item.detail = "上次运行中断，可点击重试失败任务";
            }
            if (item.status.equals("done") && item.videoId != null) completedIds.add(item.videoId);
            items.add(item);
        }
    }

    String summary() {
        int done = 0;
        int failed = 0;
        int skipped = 0;
        int cancelled = 0;
        for (Item item : items) {
            if (item.status.equals("done")) done++;
            if (item.status.equals("error")) failed++;
            if (item.status.equals("skipped")) skipped++;
            if (item.status.equals("cancelled")) cancelled++;
        }
        return "共 " + items.size() + " 条 · 成功 " + done + " · 失败 " + failed + (skipped > 0 ? " · 重复 " + skipped : "") + (cancelled > 0 ? " · 已停止 " + cancelled : "");
    }
}
