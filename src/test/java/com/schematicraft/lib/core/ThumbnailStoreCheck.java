package com.schematicraft.lib.core;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

public final class ThumbnailStoreCheck {
    private static final Checks CHECKS = new Checks("ThumbnailStoreCheck");
    private static final int FRAMES = 200;
    private static final int IMAGE_BYTES = 10;

    private static final class Bench implements ThumbnailStore.Host<String, String> {
        private final Queue<Runnable> workers = new ArrayDeque<>();
        private final Queue<Runnable> clientThread = new ArrayDeque<>();
        private final List<String> fetched = new ArrayList<>();
        private final Set<String> openImages = new HashSet<>();
        private final Set<String> liveTextures = new HashSet<>();
        private final Set<String> missing = new HashSet<>();
        private boolean registrationFails;
        private long now;
        private final ThumbnailStore<String, String> store = new ThumbnailStore<>(
                this, workers::add, clientThread::add, () -> now, 3 * IMAGE_BYTES);

        @Override
        public String load(String url) throws IOException {
            fetched.add(url);
            if (missing.contains(url)) throw new IOException("404");
            openImages.add(url);
            return url;
        }

        @Override
        public String register(String image) {
            if (registrationFails) throw new IllegalStateException("no texture");
            liveTextures.add(image);
            openImages.remove(image);
            return image;
        }

        @Override public void discard(String image) { openImages.remove(image); }
        @Override public void release(String texture) { liveTextures.remove(texture); }
        @Override public long bytes(String image) { return IMAGE_BYTES; }

        private static void run(Queue<Runnable> tasks) {
            while (!tasks.isEmpty()) tasks.remove().run();
        }

        private String show(String key, int frames) {
            String texture = null;
            for (int frame = 0; frame < frames; frame++) {
                texture = store.get(key, key + ".png");
                run(workers);
                run(clientThread);
            }
            return texture;
        }
    }

    public static void main(String[] args) {
        anImageIsFetchedOnce();
        aMissingImageBacksOff();
        aNewAddressIsTriedAtOnce();
        clearingBeforeRegistrationDropsTheImage();
        clearingBeforeTheFetchSendsNothing();
        evictionReleasesTheOldest();
        aFailedTextureClosesItsImage();
        waitingWorkIsBounded();
        imagesKeepTheirShape();
        CHECKS.finish();
    }

    private static void anImageIsFetchedOnce() {
        Bench bench = new Bench();
        CHECKS.eq("the first frame has nothing", null, bench.store.get("a", "a.png"));
        bench.store.get("a", "a.png");
        Bench.run(bench.workers);
        CHECKS.eq("waiting to register", null, bench.store.get("a", "a.png"));
        Bench.run(bench.workers);
        CHECKS.eq("one fetch while registering", List.of("a.png"), bench.fetched);
        Bench.run(bench.clientThread);
        CHECKS.eq("the image is shown", "a.png", bench.show("a", FRAMES));
        CHECKS.eq("one fetch over many frames", 1, bench.fetched.size());
    }

    private static void aMissingImageBacksOff() {
        Bench bench = new Bench();
        bench.missing.add("a.png");
        CHECKS.eq("a 404 shows nothing", null, bench.show("a", FRAMES));
        CHECKS.eq("a 404 is not repeated every frame", 1, bench.fetched.size());
        bench.now = 4_999;
        bench.show("a", FRAMES);
        CHECKS.eq("still waiting", 1, bench.fetched.size());
        bench.now = 5_000;
        bench.show("a", FRAMES);
        CHECKS.eq("one retry after five seconds", 2, bench.fetched.size());
        bench.now = 24_999;
        bench.show("a", FRAMES);
        CHECKS.eq("the wait grows", 2, bench.fetched.size());
        for (int retry = 0; retry < 10; retry++) {
            bench.now += 300_000;
            bench.show("a", FRAMES);
        }
        CHECKS.eq("the wait stops growing at five minutes", 12, bench.fetched.size());
        bench.missing.clear();
        bench.now += 300_000;
        CHECKS.eq("an image that comes back is shown", "a.png", bench.show("a", 2));
    }

    private static void aNewAddressIsTriedAtOnce() {
        Bench bench = new Bench();
        bench.missing.add("a.png");
        bench.show("a", FRAMES);
        bench.store.get("a", "new.png");
        Bench.run(bench.workers);
        CHECKS.eq("the new address is fetched", List.of("a.png", "new.png"), bench.fetched);
    }

    private static void clearingBeforeRegistrationDropsTheImage() {
        Bench bench = new Bench();
        bench.store.get("a", "a.png");
        Bench.run(bench.workers);
        bench.store.clear();
        CHECKS.eq("asked for again after the clear", null, bench.store.get("a", "a.png"));
        Bench.run(bench.clientThread);
        CHECKS.eq("the old image makes no texture", Set.of(), bench.liveTextures);
        CHECKS.eq("the old image is closed", Set.of(), bench.openImages);
        Bench.run(bench.workers);
        bench.store.get("a", "a.png");
        CHECKS.eq("the old answer does not end the new request", 0, bench.workers.size());
        Bench.run(bench.clientThread);
        CHECKS.eq("the new image is shown", "a.png", bench.store.get("a", "a.png"));
        CHECKS.eq("two fetches in all", 2, bench.fetched.size());
        bench.store.clear();
        CHECKS.eq("clearing releases textures", Set.of(), bench.liveTextures);
    }

    private static void clearingBeforeTheFetchSendsNothing() {
        Bench bench = new Bench();
        bench.store.get("a", "a.png");
        bench.store.clear();
        Bench.run(bench.workers);
        CHECKS.eq("a revoked fetch is not sent", List.of(), bench.fetched);
        CHECKS.eq("and reports nothing", 0, bench.clientThread.size());
    }

    private static void evictionReleasesTheOldest() {
        Bench bench = new Bench();
        for (String key : List.of("a", "b", "c")) bench.show(key, 2);
        bench.show("a", 1);
        bench.show("d", 2);
        CHECKS.eq("the least recently shown goes", Set.of("a.png", "c.png", "d.png"),
                bench.liveTextures);
        for (int i = 0; i < 50; i++) bench.show("more" + i, 2);
        CHECKS.eq("textures stay bounded", 3, bench.liveTextures.size());
    }

    private static void aFailedTextureClosesItsImage() {
        Bench bench = new Bench();
        bench.registrationFails = true;
        CHECKS.eq("no texture, no image", null, bench.show("a", FRAMES));
        CHECKS.eq("the image is closed", Set.of(), bench.openImages);
        CHECKS.eq("it is not repeated every frame", 1, bench.fetched.size());
        bench.registrationFails = false;
        bench.now = 5_000;
        CHECKS.eq("a later try works", "a.png", bench.show("a", 2));
    }

    private static void waitingWorkIsBounded() {
        Bench bench = new Bench();
        for (int i = 0; i < 500; i++) bench.store.get("k" + i, i + ".png");
        CHECKS.eq("queued fetches are bounded", ThumbnailStore.MAX_PENDING, bench.workers.size());
        Bench.run(bench.workers);
        bench.store.get("late", "late.png");
        CHECKS.eq("unregistered images count too", 0, bench.workers.size());
        Bench.run(bench.clientThread);
        bench.store.get("late", "late.png");
        CHECKS.eq("room again afterwards", 1, bench.workers.size());
    }

    private static void imagesKeepTheirShape() {
        CHECKS.eq("wide in the panel", new ImageScale.Size(98, 55),
                ImageScale.fit(1920, 1080, 98, 66));
        CHECKS.eq("tall in the panel", new ImageScale.Size(33, 66),
                ImageScale.fit(500, 1000, 98, 66));
        CHECKS.eq("small images fill the panel", new ImageScale.Size(66, 66),
                ImageScale.fit(16, 16, 98, 66));
        CHECKS.eq("a sliver keeps a pixel", new ImageScale.Size(98, 1),
                ImageScale.fit(10_000, 1, 98, 66));

        BufferedImage screenshot = new BufferedImage(2560, 1440, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 2560; x++) {
            for (int y = 0; y < 1440; y++) screenshot.setRGB(x, y, x % 2 == 0 ? 0xFFFFFF : 0);
        }
        BufferedImage small = ImageScale.shrinkWithin(screenshot, 512);
        CHECKS.eq("a screenshot shrinks to the limit", "512x288",
                small.getWidth() + "x" + small.getHeight());
        int grey = small.getRGB(200, 100) & 0xFF;
        CHECKS.eq("fine stripes blend", true, grey > 100 && grey < 155);
        BufferedImage icon = new BufferedImage(300, 200, BufferedImage.TYPE_INT_RGB);
        CHECKS.eq("a small image is left alone", true, icon == ImageScale.shrinkWithin(icon, 512));
        CHECKS.eq("decoding keeps twice the stored size", List.of(1, 2, 3),
                List.of(ImageScale.decodeStep(1920, 1080, 512),
                        ImageScale.decodeStep(2560, 1440, 512),
                        ImageScale.decodeStep(3500, 100, 512)));
    }
}
