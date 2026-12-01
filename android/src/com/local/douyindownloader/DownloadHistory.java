package com.local.douyindownloader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class DownloadHistory {
    static final int LIMIT = 500;
    private final List<BatchQueue.Item> items = new ArrayList<>();

    List<BatchQueue.Item> items() { return Collections.unmodifiableList(items); }

    void archive(List<BatchQueue.Item> batch) {
        for (BatchQueue.Item item : batch) {
            if (item.status.equals("waiting") || item.status.equals("parsing") || item.status.equals("downloading")) continue;
            items.remove(item);
            items.add(0, item);
        }
        while (items.size() > LIMIT) items.remove(items.size() - 1);
    }

    void restore(List<BatchQueue.Item> saved) {
        items.clear();
        for (BatchQueue.Item item : saved) {
            if (items.size() >= LIMIT) break;
            items.add(item);
        }
    }

    boolean remove(BatchQueue.Item item) { return items.remove(item); }
    void clear() { items.clear(); }
}
