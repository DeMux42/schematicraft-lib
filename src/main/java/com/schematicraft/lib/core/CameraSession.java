package com.schematicraft.lib.core;

import java.nio.file.Path;

public final class CameraSession {
    public interface Destination {
        int count();
        void saving();
        void saved(Path screenshot);
        void lost(boolean shown);
        void finished();
        void interrupted();
    }

    public static final int MAX_SHOTS = 5;
    private static final long COOLDOWN_MS = 1000;
    private static final long FAILURE_MS = 3000;

    private final Destination destination;
    private final String saveFailed;
    private boolean ended;
    private boolean armed;
    private boolean lastFailed;
    private boolean triedBefore;
    private long triedAt;

    public CameraSession(Destination destination, String saveFailed) {
        this.destination = destination;
        this.saveFailed = saveFailed;
    }

    public boolean arm(long now) {
        if (ended || armed || isWithin(COOLDOWN_MS, now)
                || destination.count() >= MAX_SHOTS) return false;
        armed = true;
        return true;
    }

    public boolean takeArmed() {
        boolean take = armed;
        armed = false;
        return take;
    }

    public void captured(long now) {
        destination.saving();
        tried(now, false);
    }

    public void saved(Path screenshot) {
        destination.saved(screenshot);
    }

    public void failed(long now) {
        tried(now, true);
        destination.lost(!ended);
    }

    private void tried(long now, boolean failed) {
        triedBefore = true;
        triedAt = now;
        lastFailed = failed;
    }

    private boolean isWithin(long span, long now) {
        return triedBefore && now - triedAt < span;
    }

    public void finish() {
        if (ended) return;
        ended = true;
        destination.finished();
    }

    public void interrupt() {
        if (ended) return;
        ended = true;
        destination.interrupted();
    }

    public String caption(long now) {
        int count = destination.count();
        String shown = count + "/" + MAX_SHOTS;
        if (lastFailed && isWithin(FAILURE_MS, now)) return "\u00a7c" + saveFailed;
        if (count >= MAX_SHOTS) {
            return "\u00a7e" + shown + " max reached  \u00a78|\u00a77  Esc to finish";
        }
        if (count == 0) {
            return "\u00a7fClick \u00a77to capture  \u00a78|\u00a77  Esc \u00a77when done";
        }
        if (isWithin(COOLDOWN_MS, now)) return "\u00a7a" + shown;
        return "\u00a7a" + shown
                + "  \u00a78|\u00a77  Click for more  \u00a78|\u00a77  Esc to finish";
    }
}
