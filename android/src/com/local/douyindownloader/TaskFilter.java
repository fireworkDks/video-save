package com.local.douyindownloader;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

enum TaskFilter {
    ALL, SAVED, FAILED;

    List<BatchQueue.Item> select(List<BatchQueue.Item> items, String query) {
        String normalized = query.trim().toLowerCase(Locale.ROOT);
        List<BatchQueue.Item> matches = new ArrayList<>();
        for (BatchQueue.Item item : items) {
            if (this == SAVED && !item.status.equals("done") || this == FAILED && !item.canRetry()) continue;
            if (normalized.isEmpty() || contains(item.title, normalized) || contains(item.link, normalized) || contains(item.videoId, normalized)) {
                matches.add(item);
            }
        }
        return matches;
    }

    private static boolean contains(String value, String query) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(query);
    }
}
