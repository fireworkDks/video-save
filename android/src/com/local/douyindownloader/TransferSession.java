package com.local.douyindownloader;

final class TransferSession {
    private int generation;
    private boolean active;
    private boolean cancelled;

    synchronized int begin() {
        if (active) throw new IllegalStateException("上一下载尚未清理完成。");
        generation++;
        active = true;
        cancelled = false;
        return generation;
    }

    synchronized boolean owns(int task) { return active && task == generation; }
    synchronized boolean isCancelled(int task) { return !owns(task) || cancelled; }
    synchronized void cancel() { if (active) cancelled = true; }

    synchronized boolean finish(int task) {
        if (!owns(task)) return false;
        active = false;
        return true;
    }
}
