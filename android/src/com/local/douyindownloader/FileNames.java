package com.local.douyindownloader;

final class FileNames {
    static String video(String title, String videoId, long timestamp) {
        String cleaned = (title == null ? "" : title).replaceAll("[<>:\"/\\\\|?*\\p{Cntrl}]", "_");
        StringBuilder prefix = new StringBuilder();
        int characters = 0;
        for (int offset = 0; offset < cleaned.length() && characters < 35; characters++) {
            int codePoint = cleaned.codePointAt(offset);
            offset += Character.charCount(codePoint);
            if (codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE) prefix.append('_');
            else prefix.appendCodePoint(codePoint);
        }
        String name = prefix.toString().trim();
        if (name.isEmpty()) name = "抖音视频";
        return name + "_" + videoId + "_" + timestamp + ".mp4";
    }
}
