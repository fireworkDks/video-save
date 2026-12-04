package com.local.douyindownloader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class ReleaseUpdatesTest {
    private static int assertions;
    private static final String LATEST = ReleaseUpdates.RELEASES + "/latest";
    private static final String TAG_PATH = "/fireworkDks/video-save/releases/tag/";
    private static final String ASSET = "https://release-assets.githubusercontent.com/fixture?signature=fixture";

    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }

    private static ReleaseUpdates.Response response(int code, String location) {
        return new ReleaseUpdates.Response(code, location, null);
    }

    private static void invalid(ReleaseUpdates.Response latest) throws IOException {
        try {
            ReleaseUpdates.check("1.0.3", url -> {
                check(url.equals(LATEST), "invalid release must not trigger an asset request");
                return latest;
            });
            throw new AssertionError("Untrusted or invalid release accepted");
        } catch (ReleaseUpdates.CheckException expected) { assertions++; }
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 2 && args[0].equals("--live")) {
            ReleaseUpdates.Release latest = ReleaseUpdates.check(args[1]);
            System.out.println(latest == null ? "No newer GitHub release" : latest.version + " · APK available: " + (latest.apk != null));
            return;
        }
        long now = 1700000000000L;
        check(ReleaseUpdates.isDue(0, now), "first foreground launch checks");
        check(!ReleaseUpdates.isDue(now - ReleaseUpdates.CHECK_INTERVAL + 1, now), "checks throttled within one day");
        check(ReleaseUpdates.isDue(now - ReleaseUpdates.CHECK_INTERVAL, now), "daily check becomes due");
        check(ReleaseUpdates.isDue(now + 1, now), "clock rollback does not suppress checks indefinitely");
        check(ReleaseUpdates.newerRelease("1.0.9", "v1.0.10", false) != null, "numeric comparison");
        check(ReleaseUpdates.newerRelease("1.10.0", "v1.9.9", false) == null, "older major/minor version is not an update");
        check(ReleaseUpdates.newerRelease("1.0.3", "v1.0.3", true) == null, "same version is not an update");
        check(ReleaseUpdates.newerRelease("1.0.3", "2.0.0-rc.1", true) == null, "prerelease version is ignored");
        check(ReleaseUpdates.newerRelease("1.0.3", "12345678900.1.1", false) == null, "version bounds prevent integer overflow");

        List<String> urls = new ArrayList<>();
        ReleaseUpdates.Release newer = ReleaseUpdates.check("1.0.3", url -> {
            urls.add(url);
            return url.equals(LATEST) ? response(302, "https://github.com" + TAG_PATH + "v1.1.0") : response(302, ASSET);
        });
        check(newer != null && newer.version.equals("1.1.0") && newer.tag.equals("v1.1.0"), "versioned tag recognized");
        check(newer.page.equals(ReleaseUpdates.RELEASES + "/tag/v1.1.0"), "release page remains on own repository");
        check(newer.apk.equals(ReleaseUpdates.RELEASES + "/download/v1.1.0/video-save-android-v1.1.0.apk"), "APK button uses public release URL not expiring CDN token");
        check(urls.equals(Arrays.asList(LATEST, newer.apk)), "only checks own release and expected asset");
        ReleaseUpdates.Release unprefixed = ReleaseUpdates.check("1.0.0", url ->
            url.equals(LATEST) ? response(302, TAG_PATH + "1.0.1") : response(302, ASSET));
        check(unprefixed.apk.equals(ReleaseUpdates.RELEASES + "/download/1.0.1/video-save-android-v1.0.1.apk"), "supports repository's existing unprefixed tag");
        check(ReleaseUpdates.check("1.0.3", url -> {
            check(url.equals(LATEST), "older release omits asset request");
            return response(302, TAG_PATH + "1.0.1");
        }) == null, "older release produces no notice");
        ReleaseUpdates.Release noAsset = ReleaseUpdates.check("1.0.0", url ->
            url.equals(LATEST) ? response(302, TAG_PATH + "1.1.0") : response(404, null));
        check(noAsset != null && noAsset.apk == null, "missing APK still opens release page");
        check(ReleaseUpdates.check("1.0.0", url -> url.equals(LATEST) ? response(302, TAG_PATH + "1.1.0") :
            response(302, "https://example.org/sample.apk")).apk == null, "untrusted asset redirect rejected");
        check(ReleaseUpdates.check("1.0.0", url -> {
            if (url.equals(LATEST)) return response(302, TAG_PATH + "1.1.0");
            throw new IOException("asset request timed out");
        }).apk == null, "known version remains usable if asset probe fails");
        invalid(response(404, null));
        invalid(response(200, null));
        for (String location : Arrays.asList("https://example.org" + TAG_PATH + "1.1.0",
            "https://github.com:444" + TAG_PATH + "1.1.0", "https://evil@github.com" + TAG_PATH + "1.1.0",
            "http://github.com" + TAG_PATH + "1.1.0", "/another/video-save/releases/tag/1.1.0",
            TAG_PATH + "1.1.0?redirect=elsewhere", TAG_PATH + "2.0.0-beta.1", TAG_PATH + "%31.1.0")) invalid(response(302, location));
        System.out.println("ReleaseUpdates: " + assertions + " assertions passed");
    }
}
