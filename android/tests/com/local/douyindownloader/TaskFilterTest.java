package com.local.douyindownloader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class TaskFilterTest {
    private static int assertions;

    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }

    private static BatchQueue.Item item(String link, String title, String status) {
        BatchQueue.Item item = new BatchQueue.Item(link);
        item.title = title;
        item.status = status;
        return item;
    }

    public static void main(String[] args) {
        BatchQueue.Item saved = item("https://v.douyin.com/AbCd/", "英语动画 Hello 😫", "done");
        saved.videoId = "7712263793598196361";
        BatchQueue.Item failed = item("https://v.douyin.com/Other/", "英语练习", "error");
        BatchQueue.Item stopped = item("https://v.douyin.com/Stopped/", "一次下载", "cancelled");
        BatchQueue.Item waiting = item("https://v.douyin.com/Waiting/", "等待识别", "waiting");
        BatchQueue.Item skipped = item("https://v.douyin.com/Duplicate/", "另一条英语动画", "skipped");
        List<BatchQueue.Item> items = Arrays.asList(waiting, stopped, saved, failed, skipped);
        check(TaskFilter.ALL.select(items, "  ").equals(items), "blank search preserves order and all states");
        check(TaskFilter.SAVED.select(items, "").equals(Arrays.asList(saved)), "saved tab excludes missing success states");
        check(TaskFilter.FAILED.select(items, "").equals(Arrays.asList(stopped, failed)), "unfinished tab includes failed and stopped, not queued or skipped");
        check(TaskFilter.ALL.select(items, "英语").equals(Arrays.asList(saved, failed, skipped)), "Chinese title queries preserve order");
        check(TaskFilter.SAVED.select(items, "  HELLO 😫 ").equals(Arrays.asList(saved)), "search trims whitespace and keeps emoji intact");
        check(TaskFilter.ALL.select(items, "v.douyin.com/abcd").equals(Arrays.asList(saved)), "case-insensitive short link search");
        check(TaskFilter.ALL.select(items, saved.videoId).equals(Arrays.asList(saved)), "search video ID including when others have no ID");
        check(TaskFilter.FAILED.select(items, "英语").equals(Arrays.asList(failed)), "keyword combines with filter");
        check(TaskFilter.FAILED.select(items, "missing").isEmpty(), "no results leave source unchanged");
        List<BatchQueue.Item> history = new ArrayList<>();
        for (int index = 0; index < 500; index++) history.add(item("https://v.douyin.com/" + index + "/", "历史 " + index, "done"));
        check(TaskFilter.SAVED.select(history, "历史 499").equals(Arrays.asList(history.get(499))), "search covers history beyond initial display limit");
        System.out.println("TaskFilter: " + assertions + " assertions passed");
    }
}
