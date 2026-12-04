package com.local.douyindownloader;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class BatchQueueTest {
    private static int assertions;
    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }
    private static void invalid(String text) {
        try { ShareLinks.extract(text); throw new AssertionError("Must reject invalid input"); }
        catch (Exception expected) { assertions++; }
    }
    public static void main(String[] args) throws Exception {
        String firstId = "7696128823116596465";
        String secondId = "7687061602961967750";
        String first = "https://www.douyin.com/video/" + firstId;
        String second = "https://www.douyin.com/video/" + secondId;
        List<String> links = ShareLinks.extract("分享【作品】https://v.douyin.com/ABC/。\n" + first + "?foo=1\n" + first + "?foo=2\nhttps://www.douyin.com/?modal_id=" + secondId);
        check(links.size() == 3, "extract multiple shares and dedupe full URLs");
        check(links.get(0).equals("https://v.douyin.com/ABC/"), "preserve input order");
        check(links.get(1).equals(first), "canonical full video URL");
        check(links.get(2).equals(second), "canonical modal URL");
        check(ShareLinks.extract("https\\://v.douyin.com/ABC/").size() == 1, "escaped share text");
        check(ShareLinks.extract("https://v.douyin.com/ABC/?source=x https://v.douyin.com/ABC/").size() == 1, "short URL tracking dedupe");
        invalid("https://v.douyin.com.evil.example/ABC/");
        invalid("https://evil@v.douyin.com/ABC/");
        invalid("https://v.douyin.com:1234/ABC/");
        invalid("https://www.douyin.com/user/123");
        invalid("https://v.douyin.com/");
        invalid("no link");
        StringBuilder many = new StringBuilder();
        for (int index = 0; index < 21; index++) many.append("https://v.douyin.com/code").append(index).append("/\n");
        invalid(many.toString());
        invalid(new String(new char[60001]).replace('\0', 'x'));

        BatchQueue queue = new BatchQueue();
        queue.start(Arrays.asList(first, second, "https://v.douyin.com/ABC/"));
        check(queue.next().link.equals(first), "first starts");
        check(queue.next() == null, "never two active items");
        check(queue.downloading(firstId, "first"), "parse success starts download");
        queue.finish("done", "saved", "content://first");
        check(queue.next().link.equals(second), "success continues");
        queue.finish("error", "network", null);
        check(queue.next() != null, "failure continues");
        check(!queue.downloading(firstId, "same video"), "duplicate resolved ID skipped");
        check(queue.current() == null, "skip releases active item");
        check(queue.next() == null && !queue.running(), "end unlocks queue");
        check(queue.items().get(0).status.equals("done"), "completed remains done");
        check(queue.items().get(2).status.equals("skipped"), "duplicate visible");
        check(queue.retryFailures(), "retry error only");
        check(queue.next().link.equals(second), "successful video not repeated");
        queue.downloading(secondId, "second");
        queue.stop();
        check(!queue.running(), "stop prevents auto-start");
        queue.finish("cancelled", "user stop", null);
        check(queue.next() == null, "cancel callback cannot advance");
        check(queue.retryFailures(), "cancelled item can retry");
        queue.next();
        check(queue.downloading(secondId, "second"), "retry parses afresh");
        queue.finish("done", "saved", "content://second");
        queue.next();
        check(queue.summary().contains("成功 2"), "accurate summary");

        queue.start(Arrays.asList(first, second));
        queue.next();
        queue.stop();
        queue.finish("cancelled", "stopped", null);
        check(queue.items().get(1).status.equals("cancelled"), "waiting tasks marked stopped");
        check(queue.next() == null, "waiting tasks never start after stop");
        check(queue.retryFailures(), "retry all stopped");
        queue.next();
        List<BatchQueue.Item> saved = new ArrayList<>(queue.items());
        BatchQueue restored = new BatchQueue();
        restored.restore(saved);
        check(!restored.running() && restored.current() == null, "restart never auto-downloads");
        check(restored.items().get(0).status.equals("error"), "interrupted active item recoverable");
        check(restored.items().get(1).status.equals("error"), "interrupted waiting item recoverable");
        check(restored.retryFailures(), "restart can retry unfinished batch");
        check(restored.next() != null, "fresh task starts after restart");
        try {
            restored.start(Arrays.asList(first));
            throw new AssertionError("Cannot replace a running batch");
        } catch (IllegalStateException expected) { assertions++; }
        BatchQueue betweenItems = new BatchQueue();
        betweenItems.start(Arrays.asList(first, second));
        betweenItems.next();
        betweenItems.downloading(firstId, "first");
        betweenItems.finish("done", "saved", "content://first");
        betweenItems.stop();
        check(betweenItems.next() == null, "stop between items prevents scheduled next item");
        check(betweenItems.items().get(0).status.equals("done"), "stop keeps completed file record");
        check(betweenItems.items().get(1).status.equals("cancelled"), "stop between items marks waiting item cancelled");
        BatchQueue restoredSuccess = new BatchQueue();
        restoredSuccess.restore(new ArrayList<>(betweenItems.items()));
        check(restoredSuccess.items().get(0).fileUri.equals("content://first"), "restart keeps file record");
        check(restoredSuccess.retryFailures(), "restart retries only unfinished item");
        check(restoredSuccess.next().link.equals(second), "restart skips successful first item");
        BatchQueue individually = new BatchQueue();
        individually.start(Arrays.asList(first, second, "https://v.douyin.com/ABC/"));
        BatchQueue.Item active = individually.next();
        check(!individually.cancelWaiting(active), "current must wait for operation cleanup");
        check(individually.cancelWaiting(individually.items().get(1)), "can cancel waiting item");
        check(individually.current() == active && individually.running(), "waiting cancel leaves current running");
        individually.finish("cancelled", "user cancelled parsing", null);
        check(individually.next().link.endsWith("ABC/"), "cancel parsing continues other waiting items");
        individually.downloading(secondId, "third");
        individually.finish("cancelled", "download cleanup done", null);
        check(individually.next() == null && !individually.running(), "cancel final download unlocks queue");
        individually.start(Arrays.asList(second));
        check(individually.next().link.equals(second), "new single task works after cancelled batch");
        individually.finish("error", "parse timeout", null);
        individually.next();
        individually.start(Arrays.asList(first));
        check(individually.next().link.equals(first), "second failure then new single task");
        check(individually.downloading(firstId, "new"), "fresh batch has no stale completed ID");
        individually.finish("done", "saved", "content://new");
        check(!individually.cancelWaiting(individually.items().get(0)), "completed item cannot be cancelled");

        BatchQueue selective = new BatchQueue();
        selective.start(Arrays.asList(first, second, "https://v.douyin.com/ABC/"));
        BatchQueue.Item savedItem = selective.next();
        selective.downloading(firstId, "saved");
        selective.finish("done", "saved", "content://saved");
        BatchQueue.Item failedItem = selective.next();
        selective.finish("error", "network", null);
        BatchQueue.Item stoppedItem = selective.next();
        selective.finish("cancelled", "stopped", null);
        selective.next();
        check(selective.hasFailures(), "retry availability includes failed and stopped items");
        check(!selective.retry(savedItem), "single retry cannot overwrite saved item");
        check(!selective.retry(new BatchQueue.Item(failedItem.link)), "only retry a current-batch item in place");
        check(selective.retry(stoppedItem), "retry selected stopped item");
        check(!selective.retry(failedItem), "cannot retry another item while running");
        check(selective.next() == stoppedItem, "single retry skips earlier failure");
        check(failedItem.status.equals("error") && failedItem.detail.equals("network"), "unselected failure retains diagnostics");
        check(savedItem.status.equals("done") && savedItem.fileUri.equals("content://saved"), "existing success remains playable");
        check(!selective.downloading(firstId, "duplicate"), "retry still skips a previously saved ID");
        check(selective.next() == null && selective.hasFailures(), "single retry ends without touching other failures");
        check(selective.retry(failedItem) && selective.next() == failedItem, "remaining failure can be retried later");
        check(selective.downloading(secondId, "recovered"), "remaining work can finish normally");
        selective.finish("done", "saved", "content://recovered");
        check(selective.next() == null && !selective.hasFailures(), "no retry action once all failures are resolved");
        System.out.println("ShareLinks + BatchQueue: " + assertions + " assertions passed");
    }
}
