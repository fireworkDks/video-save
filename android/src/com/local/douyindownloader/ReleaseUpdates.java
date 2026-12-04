package com.local.douyindownloader;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ReleaseUpdates {
    static final String PROJECT = "https://github.com/fireworkDks/video-save";
    static final String RELEASES = PROJECT + "/releases";
    static final long CHECK_INTERVAL = 24L * 60 * 60 * 1000;
    private static final String NUMBER = "(0|[1-9][0-9]{0,8})";
    private static final Pattern VERSION = Pattern.compile("v?" + NUMBER + "\\." + NUMBER + "\\." + NUMBER);

    interface HeadRequest {
        Response request(String address) throws IOException;
    }

    static final class CheckException extends IOException {
        CheckException(String message) { super(message); }
    }

    static final class Response {
        final int status;
        final String location;
        final String contentType;

        Response(int status, String location, String contentType) {
            this.status = status;
            this.location = location;
            this.contentType = contentType;
        }
    }

    static final class Release {
        final String tag;
        final String version;
        final String page;
        final String apk;

        private Release(String tag, boolean hasApk) {
            this.tag = tag;
            version = tag.startsWith("v") ? tag.substring(1) : tag;
            page = RELEASES + "/tag/" + tag;
            apk = hasApk ? apkUrl(tag) : null;
        }
    }

    static boolean isDue(long lastCheck, long now) {
        return lastCheck <= 0 || lastCheck > now || now - lastCheck >= CHECK_INTERVAL;
    }

    static Release newerRelease(String installed, String tag, boolean hasApk) {
        Matcher current = VERSION.matcher(installed);
        Matcher latest = VERSION.matcher(tag);
        if (!current.matches() || !latest.matches()) return null;
        for (int part = 1; part <= 3; part++) {
            int order = Integer.compare(Integer.parseInt(latest.group(part)), Integer.parseInt(current.group(part)));
            if (order != 0) return order > 0 ? new Release(tag, hasApk) : null;
        }
        return null;
    }

    static Release check(String installed) throws IOException {
        return check(installed, ReleaseUpdates::head);
    }

    static Release check(String installed, HeadRequest request) throws IOException {
        if (!VERSION.matcher(installed).matches()) throw new CheckException("无法识别当前安装版本。");
        Response latest = request.request(RELEASES + "/latest");
        if (latest.status == 404) throw new CheckException("未找到公开正式 Release，或仓库不可公开访问。");
        String tag = isRedirect(latest.status) ? tagFromLocation(latest.location) : null;
        if (tag == null) throw new CheckException("GitHub 未返回可识别的正式版本，可打开发布页查看。");
        Release update = newerRelease(installed, tag, false);
        if (update == null) return null;
        boolean hasApk = false;
        try {
            Response asset = request.request(apkUrl(tag));
            hasApk = (isRedirect(asset.status) && isAssetLocation(asset.location)) ||
                (asset.status == 200 && ("application/vnd.android.package-archive".equals(asset.contentType) || "application/octet-stream".equals(asset.contentType)));
        } catch (IOException unavailable) { }
        return new Release(tag, hasApk);
    }

    private static String apkUrl(String tag) {
        String version = tag.startsWith("v") ? tag.substring(1) : tag;
        return RELEASES + "/download/" + tag + "/video-save-android-v" + version + ".apk";
    }

    private static String tagFromLocation(String location) {
        if (location == null) return null;
        try {
            URI target = URI.create(PROJECT).resolve(location);
            String prefix = "/fireworkDks/video-save/releases/tag/";
            String path = target.getRawPath();
            if (!isHttpsHost(target, "github.com") || target.getRawQuery() != null || target.getRawFragment() != null || path == null || !path.startsWith(prefix)) return null;
            String tag = path.substring(prefix.length());
            return VERSION.matcher(tag).matches() ? tag : null;
        } catch (IllegalArgumentException invalid) { return null; }
    }

    private static boolean isAssetLocation(String location) {
        if (location == null) return false;
        try {
            URI target = URI.create(location);
            return isHttpsHost(target, "release-assets.githubusercontent.com");
        } catch (IllegalArgumentException invalid) { return false; }
    }

    private static boolean isHttpsHost(URI target, String host) {
        return "https".equals(target.getScheme()) && host.equalsIgnoreCase(target.getHost()) &&
            target.getRawUserInfo() == null && (target.getPort() == -1 || target.getPort() == 443);
    }

    private static boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private static Response head(String address) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        try {
            connection.setRequestMethod("HEAD");
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            connection.setRequestProperty("User-Agent", "VideoSave-Android");
            return new Response(connection.getResponseCode(), connection.getHeaderField("Location"), connection.getContentType());
        } finally { connection.disconnect(); }
    }
}
