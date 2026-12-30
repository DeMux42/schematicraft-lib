package com.schematicraft.lib.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class CameraSessionCheck {
    private static final Checks CHECKS = new Checks("CameraSessionCheck");
    private static final String SAVE_FAILED = "not saved";

    private static final class Album implements CameraSession.Destination {
        private final List<Path> shots = new ArrayList<>();
        private final List<String> endings = new ArrayList<>();

        @Override public int count() { return shots.size(); }
        @Override public void saving() { }
        @Override public void saved(Path screenshot) { shots.add(screenshot); }
        @Override public void lost(boolean shown) { }
        @Override public void finished() { endings.add("finished " + shots.size()); }
        @Override public void interrupted() { endings.add("interrupted " + shots.size()); }
    }

    public static void main(String[] args) {
        countsUpToFive();
        reportsAFailedSave();
        endsOnce();
        CHECKS.finish();
    }

    private static void countsUpToFive() {
        Album album = new Album();
        CameraSession camera = new CameraSession(album, SAVE_FAILED);
        CHECKS.eq("nothing is claimed before the first shot", false,
                camera.caption(0).contains("/5"));
        long now = 0;
        for (int shot = 1; shot <= CameraSession.MAX_SHOTS; shot++) {
            CHECKS.eq("shot " + shot + " is taken", true, camera.arm(now));
            CHECKS.eq("a second click waits for shot " + shot, false, camera.arm(now));
            CHECKS.eq("shot " + shot + " is captured once", List.of(true, false),
                    List.of(camera.takeArmed(), camera.takeArmed()));
            camera.captured(now);
            camera.saved(Path.of(shot + ".png"));
            CHECKS.eq("shot " + shot + " is counted", true,
                    camera.caption(now).contains(shot + "/5"));
            CHECKS.eq("the camera rests after shot " + shot, false, camera.arm(now + 999));
            now += 1000;
        }
        CHECKS.eq("there is no sixth shot", false, camera.arm(now));
        CHECKS.eq("the draft holds five shots", 5, album.shots.size());
    }

    private static void reportsAFailedSave() {
        Album album = new Album();
        CameraSession camera = new CameraSession(album, SAVE_FAILED);
        camera.arm(0);
        camera.takeArmed();
        camera.failed(0);
        CHECKS.eq("a failed save adds nothing", 0, album.shots.size());
        CHECKS.eq("a failed save is said", true, camera.caption(0).contains(SAVE_FAILED));
        CHECKS.eq("a failed save shows no count", false, camera.caption(0).contains("/5"));
        CHECKS.eq("the message clears", false, camera.caption(3000).contains(SAVE_FAILED));
        CHECKS.eq("another try is allowed", true, camera.arm(1000));
        camera.captured(1000);
        camera.saved(Path.of("1.png"));
        CHECKS.eq("a later success replaces the message", true,
                camera.caption(1000).contains("1/5"));
    }

    private static void endsOnce() {
        Album finished = new Album();
        CameraSession camera = new CameraSession(finished, SAVE_FAILED);
        camera.finish();
        camera.interrupt();
        CHECKS.eq("zero shots finish once", List.of("finished 0"), finished.endings);
        CHECKS.eq("a finished camera takes no shot", false, camera.arm(5000));

        Album interrupted = new Album();
        CameraSession cut = new CameraSession(interrupted, SAVE_FAILED);
        cut.captured(0);
        cut.saved(Path.of("1.png"));
        cut.interrupt();
        cut.finish();
        CHECKS.eq("an interruption keeps the shots and never finishes",
                List.of("interrupted 1"), interrupted.endings);
    }
}
