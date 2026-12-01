package com.local.douyindownloader;

final class ParseSession {
    private int generation;
    private boolean active;
    private String videoId;

    synchronized int begin(String initialId) {
        generation++;
        active = true;
        videoId = initialId;
        return generation;
    }

    synchronized boolean isActive(int task) { return active && generation == task; }
    synchronized boolean isParsing() { return active; }
    synchronized String videoId(int task) { return isActive(task) ? videoId : null; }

    synchronized boolean bind(int task, String resolvedId) {
        if (!isActive(task) || resolvedId == null || !resolvedId.matches("\\d{15,22}")) return false;
        if (videoId != null && !videoId.equals(resolvedId)) return false;
        videoId = resolvedId;
        return true;
    }

    synchronized boolean finish(int task, String resultId) {
        if (!isActive(task) || videoId == null || !videoId.equals(resultId)) return false;
        active = false;
        return true;
    }

    synchronized void cancel() {
        generation++;
        active = false;
        videoId = null;
    }
}
