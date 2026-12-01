package com.local.douyindownloader;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;

public final class DownloadHistoryTest {
    private static int assertions;
    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        DownloadHistory history = new DownloadHistory();
        BatchQueue.Item first = new BatchQueue.Item("https://v.douyin.com/A/");
        first.status = "done";
        first.fileUri = "content://saved";
        first.received = 12345;
        BatchQueue.Item second = new BatchQueue.Item("https://v.douyin.com/B/");
        second.status = "error";
        BatchQueue.Item active = new BatchQueue.Item("https://v.douyin.com/C/");
        active.status = "parsing";
        history.archive(Arrays.asList(first, second, active));
        check(history.items().size() == 2, "archive only finished tasks");
        check(history.items().get(0) == second, "newest records first");
        check(history.items().get(1).fileUri.equals("content://saved"), "preserve saved URI");
        check(history.items().get(1).received == 12345, "preserve actual size");
        history.archive(Arrays.asList(first));
        check(history.items().size() == 2, "same item not archived twice");
        check(history.remove(first), "single record removable");
        check(first.fileUri.equals("content://saved"), "record removal does not delete file reference");
        List<BatchQueue.Item> many = new ArrayList<>();
        for (int index = 0; index < 510; index++) {
            BatchQueue.Item item = new BatchQueue.Item("https://v.douyin.com/" + index + "/");
            item.status = "done";
            many.add(item);
        }
        history.archive(many);
        check(history.items().size() == 500, "cap retained history");
        check(history.items().get(0) == many.get(509), "keep newest within cap");
        DownloadHistory restored = new DownloadHistory();
        restored.restore(new ArrayList<>(history.items()));
        check(restored.items().size() == 500 && restored.items().get(0) == many.get(509), "restore order and limit");
        restored.clear();
        check(restored.items().isEmpty(), "clear records");
        BatchQueue queue = new BatchQueue();
        queue.start(Arrays.asList(first.link, second.link));
        BatchQueue.Item current = queue.next();
        check(!queue.removeFinished(current), "cannot remove active task");
        check(!queue.removeFinished(queue.items().get(1)), "waiting task requires cancellation first");
        queue.cancelWaiting(queue.items().get(1));
        check(queue.removeFinished(queue.items().get(1)), "cancelled task removable");
        queue.finish("done", "saved", "content://saved");
        check(queue.removeFinished(current), "finished task removable");
        check(queue.next() == null, "removal cannot start unexpected task");
        System.out.println("DownloadHistory: " + assertions + " assertions passed");
    }
}
