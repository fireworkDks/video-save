package com.local.douyindownloader;

import java.net.URI;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ShareLinks {
    static final int LIMIT = 20;
    static final int MAX_TEXT = 60000;
    private static final Pattern LINK = Pattern.compile("https?://[^\\s<>\"'，。！？；、【】（）]+|(?<![\\w.])(?:v|www)\\.douyin\\.com/[^\\s<>\"'，。！？；、【】（）]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern ID = Pattern.compile("/(?:share/)?video/(\\d{15,22})(?:/|$)");

    static List<String> extract(String text) throws Exception {
        if (text == null || text.length() > MAX_TEXT) throw new Exception("分享内容过长，请分批添加（每批最多 20 条）。");
        Map<String, String> links = new LinkedHashMap<>();
        Matcher matcher = LINK.matcher(text.replace("\\:", ":").replace("&amp;", "&"));
        while (matcher.find()) {
            String value = matcher.group().replaceAll("[.,!?;:)\\]}）】》]+$", "");
            if (!value.toLowerCase(java.util.Locale.ROOT).startsWith("http")) value = "https://" + value;
            try {
                URI uri = new URI(value);
                String host = uri.getHost();
                if (host == null || uri.getUserInfo() != null || uri.getPort() != -1 && uri.getPort() != 443) continue;
                host = host.toLowerCase(java.util.Locale.ROOT);
                if (!(host.equals("douyin.com") || host.endsWith(".douyin.com") || host.equals("iesdouyin.com") || host.endsWith(".iesdouyin.com"))) continue;
                String path = uri.getPath();
                if (path == null) continue;
                String videoId = videoId(uri);
                String key;
                if (videoId != null) {
                    key = "id:" + videoId;
                    value = "https://www.douyin.com/video/" + videoId;
                } else if (host.equals("v.douyin.com") && path.length() > 1) {
                    key = "short:" + path.replaceAll("/+$", "");
                    value = "https://v.douyin.com" + path;
                } else continue;
                links.putIfAbsent(key, value);
                if (links.size() > LIMIT) throw new TooManyLinks();
            } catch (TooManyLinks error) {
                throw new Exception("每批最多 20 个不同的视频链接，请分批添加；本次未启动任何下载。");
            } catch (Exception ignored) { }
        }
        if (links.isEmpty()) throw new Exception("没有找到抖音视频链接。可粘贴多段分享文字，自动提取和去重。");
        return new ArrayList<>(links.values());
    }

    private static String videoId(URI uri) throws Exception {
        Matcher match = ID.matcher(uri.getPath());
        if (match.find()) return match.group(1);
        String query = uri.getRawQuery();
        if (query != null) for (String pair : query.split("&")) {
            String[] parts = pair.split("=", 2);
            if (parts.length == 2 && parts[0].equals("modal_id")) {
                String value = URLDecoder.decode(parts[1], "UTF-8");
                if (value.matches("\\d{15,22}")) return value;
            }
        }
        return null;
    }

    private static final class TooManyLinks extends Exception { }
}
