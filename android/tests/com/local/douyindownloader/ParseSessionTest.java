package com.local.douyindownloader;

public final class ParseSessionTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        String firstId = "7696128823116596465";
        String secondId = "7687061602961967750";
        ParseSession session = new ParseSession();
        int first = session.begin(null);
        check(session.bind(first, firstId), "first shortlink binds");
        check(session.finish(first, firstId), "first video succeeds");
        check(!session.isParsing(), "success unlocks next task");
        int second = session.begin(null);
        check(session.videoId(second) == null, "second task starts without old ID");
        check(!session.bind(first, firstId), "late first-page callback cannot bind second task");
        check(!session.finish(first, firstId), "late first result cannot finish second task");
        check(session.bind(second, secondId), "second link resolves independently");
        check(!session.finish(second, firstId), "wrong media rejected");
        check(!session.bind(second, firstId), "navigation cannot switch target");
        check(session.finish(second, secondId), "second succeeds");
        int cancelled = session.begin(null);
        session.cancel();
        int replacement = session.begin(firstId);
        check(!session.bind(cancelled, secondId), "cancelled redirect ignored");
        check(!session.finish(cancelled, secondId), "cancelled script callback ignored");
        check(session.finish(replacement, firstId), "retry succeeds after cancellation");
        int timedOut = session.begin(secondId);
        session.cancel();
        check(!session.isActive(timedOut), "timeout invalidates callback");
        int fresh = session.begin(firstId);
        check(!session.isActive(timedOut), "old timeout cannot stop new task");
        check(session.finish(fresh, firstId), "success after timeout");
        ParseSession restarted = new ParseSession();
        check(!restarted.isParsing(), "restart has no busy task");
        int afterRestart = restarted.begin(null);
        check(restarted.bind(afterRestart, secondId), "restart resolves new link");
        check(restarted.finish(afterRestart, secondId), "restart finishes new video");
        System.out.println("ParseSession: 20 lifecycle assertions passed");
    }
}
