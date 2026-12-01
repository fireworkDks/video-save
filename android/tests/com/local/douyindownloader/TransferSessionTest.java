package com.local.douyindownloader;

public final class TransferSessionTest {
    private static int assertions;
    private static void check(boolean condition, String message) {
        assertions++;
        if (!condition) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        TransferSession transfer = new TransferSession();
        int first = transfer.begin();
        check(transfer.owns(first), "first owns callbacks");
        transfer.cancel();
        check(transfer.isCancelled(first), "cancel reaches download worker");
        try {
            transfer.begin();
            throw new AssertionError("must wait for cleanup");
        } catch (IllegalStateException expected) { assertions++; }
        check(transfer.finish(first), "cleanup releases first");
        int second = transfer.begin();
        check(!transfer.owns(first), "old completion cannot finish second");
        check(transfer.isCancelled(first), "old progress is ignored");
        check(!transfer.finish(first), "late cleanup cannot release second");
        check(!transfer.isCancelled(second), "new transfer has fresh cancellation state");
        check(transfer.finish(second), "second download succeeds");
        check(!transfer.finish(second), "duplicate completion is rejected");
        int third = transfer.begin();
        check(!transfer.isCancelled(third), "failure then retry starts cleanly");
        check(transfer.finish(third), "retry completes");
        System.out.println("TransferSession: " + assertions + " assertions passed");
    }
}
