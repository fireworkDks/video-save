package com.local.douyindownloader;

import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;

public final class FileNamesTest {
    private static int assertions;
    private static final String VIDEO_ID = "7712263793598196361";
    private static final long TIMESTAMP = 1796128136757L;
    private static final String SUFFIX = "_" + VIDEO_ID + "_" + TIMESTAMP + ".mp4";

    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }

    private static String name(String title) throws Exception {
        String filename = FileNames.video(title, VIDEO_ID, TIMESTAMP);
        StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(filename));
        check(filename.endsWith(SUFFIX), "video ID and timestamp retained");
        check(filename.getBytes(StandardCharsets.UTF_8).length + 40 < 255, "room for MediaStore pending prefix");
        return filename;
    }

    public static void main(String[] args) throws Exception {
        String reported = "《快开门，快憋不住啦!》 门外的Spiky：快开门！真的要憋不住啦！😫\n门里的哥哥：薯片咔嚓，汽水咕嘟……HUH？";
        check(Character.isHighSurrogate(reported.charAt(34)), "reported title splits emoji at old boundary");
        String fixed = name(reported);
        check(fixed.startsWith(reported.substring(0, 34) + "😫"), "reported emoji remains complete");
        check(name("test").equals("test" + SUFFIX), "ordinary filename unchanged");
        check(name(null).equals("抖音视频" + SUFFIX), "null title fallback");
        check(name("   ").equals("抖音视频" + SUFFIX), "blank title fallback");
        check(name("bad<>:\"/\\|?*\n\t").equals("bad___________" + SUFFIX), "unsafe characters replaced");
        check(name("before\uD83Dafter\uDE2B").equals("before_after_" + SUFFIX), "unpaired surrogates repaired");
        StringBuilder longTitle = new StringBuilder();
        for (int index = 0; index < 100; index++) longTitle.append("😫");
        String emojiName = name(longTitle.toString());
        check(emojiName.codePointCount(0, emojiName.length() - SUFFIX.length()) == 35, "limit counts code points");
        for (int index = 0; index <= 40; index++) {
            StringBuilder boundary = new StringBuilder();
            for (int count = 0; count < index; count++) boundary.append('字');
            name(boundary + "😫after");
        }
        System.out.println("FileNames: " + assertions + " assertions passed");
    }
}
