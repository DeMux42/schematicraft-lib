package com.schematicraft.lib.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.schematicraft.lib.config.ModConfig;
import com.schematicraft.lib.core.ImageScale;
import com.schematicraft.lib.core.ThumbnailStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Iterator;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

public class ThumbnailCache {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    private static final int MAX_RESPONSE_BYTES = 4 * 1024 * 1024;

    private static final int MAX_IMAGE_PIXELS = 8_000_000;

    private static final long MAX_CACHE_BYTES = 64L * 1024 * 1024;

    private static final int MAX_TEXTURE_EDGE = 512;

    private static final int MAX_REDIRECTS = 3;

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);

    private static final Executor WORKERS = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "Schematicraft-Thumbnail");
        t.setDaemon(true);
        return t;
    });

    private static final ThumbnailCache INSTANCE = new ThumbnailCache();
    public static ThumbnailCache get() { return INSTANCE; }

    public record Thumbnail(ResourceLocation location, int width, int height) {}

    private final ThumbnailStore<NativeImage, Thumbnail> store = new ThumbnailStore<>(
            new Textures(), WORKERS, task -> Minecraft.getInstance().execute(task),
            () -> System.nanoTime() / 1_000_000, MAX_CACHE_BYTES);

    private final HttpClient httpClient = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(CONNECT_TIMEOUT)
            .build();

    private ThumbnailCache() {}

    @Nullable
    public Thumbnail get(String schematicId, @Nullable String url) {
        return url == null || url.isEmpty() ? null : store.get(schematicId, url);
    }

    @Nullable
    public ResourceLocation getTexture(String schematicId, @Nullable String url) {
        Thumbnail thumbnail = get(schematicId, url);
        return thumbnail == null ? null : thumbnail.location();
    }

    public void clear() {
        store.clear();
    }

    private final class Textures implements ThumbnailStore.Host<NativeImage, Thumbnail> {
        @Nullable
        @Override
        public NativeImage load(String url) throws IOException, InterruptedException {
            try {
                byte[] body = fetchBounded(url);
                BufferedImage image = body == null ? null : decodeBounded(body);
                return image == null ? null : toNative(image);
            } catch (IOException | RuntimeException e) {
                LOGGER.debug("Thumbnail could not be loaded: {}", e.getMessage());
                throw e;
            }
        }

        @Override
        public Thumbnail register(NativeImage image) {
            DynamicTexture texture = new DynamicTexture(image);
            try {
                texture.setFilter(true, false);
                ResourceLocation location = Minecraft.getInstance().getTextureManager()
                        .register("schematicraft_thumb", texture);
                return new Thumbnail(location, image.getWidth(), image.getHeight());
            } catch (RuntimeException e) {
                LOGGER.debug("Thumbnail could not be registered: {}", e.getMessage());
                texture.close();
                throw e;
            }
        }

        @Override
        public void discard(NativeImage image) {
            image.close();
        }

        @Override
        public void release(Thumbnail thumbnail) {
            Minecraft.getInstance().getTextureManager().release(thumbnail.location());
        }

        @Override
        public long bytes(NativeImage image) {
            return (long) image.getWidth() * image.getHeight() * 4L;
        }
    }

    private static NativeImage toNative(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        NativeImage pixels = new NativeImage(width, height, false);
        try {
            int[] row = new int[width];
            for (int y = 0; y < height; y++) {
                image.getRGB(0, y, width, 1, row, 0, width);
                for (int x = 0; x < width; x++) {
                    int argb = row[x];
                    pixels.setPixelRGBA(x, y, (argb & 0xFF00FF00)
                            | (argb & 0xFF) << 16 | (argb >> 16) & 0xFF);
                }
            }
            return pixels;
        } catch (RuntimeException e) {
            pixels.close();
            throw e;
        }
    }

    private byte[] fetchBounded(String url) throws IOException, InterruptedException {
        String current = url;

        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (!isFetchAllowed(current)) {
                return null;
            }

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(current))
                    .timeout(REQUEST_TIMEOUT)
                    .GET()
                    .build();

            HttpResponse<InputStream> response =
                    httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            int status = response.statusCode();

            if (status >= 300 && status < 400) {
                Optional<String> location = response.headers().firstValue("location");
                response.body().close();
                if (location.isEmpty()) {
                    return null;
                }
                current = URI.create(current).resolve(location.get()).toString();
                continue;
            }

            if (status != 200) {
                response.body().close();
                LOGGER.debug("Thumbnail fetch returned HTTP {}", status);
                return null;
            }

            if (!isSupportedContentType(response.headers().firstValue("content-type").orElse(""))) {
                response.body().close();
                LOGGER.debug("Thumbnail fetch returned an unsupported content type");
                return null;
            }

            return readBounded(response.body());
        }

        LOGGER.debug("Thumbnail fetch exceeded the redirect limit");
        return null;
    }

    private static boolean isSupportedContentType(String contentType) {
        String value = contentType.toLowerCase(Locale.ROOT);
        return value.startsWith("image/png") || value.startsWith("image/jpeg");
    }

    private static byte[] readBounded(InputStream stream) throws IOException {
        try (stream) {
            byte[] buffer = new byte[8192];
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            int total = 0;
            int read;
            while ((read = stream.read(buffer)) != -1) {
                total += read;
                if (total > MAX_RESPONSE_BYTES) {
                    LOGGER.debug("Thumbnail exceeded the {} byte limit", MAX_RESPONSE_BYTES);
                    return null;
                }
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    private static boolean isFetchAllowed(String url) {
        if (!ModConfig.isMediaUrlAllowed(url)) {
            LOGGER.debug("Blocked thumbnail URL that is not an allowed media destination");
            return false;
        }

        final String host;
        try {
            host = URI.create(url).getHost();
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (host == null || host.isEmpty()) {
            return false;
        }

        boolean loopbackPermitted = ModConfig.isInsecureLocalhostAllowed();

        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            if (addresses.length == 0) {
                return false;
            }
            for (InetAddress address : addresses) {
                if (isBlockedAddress(address, loopbackPermitted)) {
                    LOGGER.debug("Blocked thumbnail URL resolving to a non-public address");
                    return false;
                }
            }
        } catch (UnknownHostException e) {
            return false;
        }

        return true;
    }

    private static boolean isBlockedAddress(InetAddress address, boolean loopbackPermitted) {
        if (address.isLoopbackAddress()) {
            return !loopbackPermitted;
        }
        if (address.isAnyLocalAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }

        byte[] raw = address.getAddress();
        if (address instanceof Inet4Address && raw.length == 4) {
            int first = raw[0] & 0xFF;
            int second = raw[1] & 0xFF;
            if (first == 100 && second >= 64 && second <= 127) {
                return true;
            }
            if (first == 0 || first >= 240) {
                return true;
            }
        } else if (address instanceof Inet6Address && raw.length == 16) {
            if ((raw[0] & 0xFE) == 0xFC) {
                return true;
            }
        }

        return false;
    }

    private static BufferedImage decodeBounded(byte[] imageData) throws IOException {
        try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(imageData))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                LOGGER.debug("No image reader for thumbnail data");
                return null;
            }

            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                long pixels = (long) width * height;
                if (pixels > MAX_IMAGE_PIXELS) {
                    LOGGER.debug("Thumbnail exceeded the {} pixel limit", MAX_IMAGE_PIXELS);
                    return null;
                }
                ImageReadParam sampling = reader.getDefaultReadParam();
                int step = ImageScale.decodeStep(width, height, MAX_TEXTURE_EDGE);
                sampling.setSourceSubsampling(step, step, 0, 0);
                return ImageScale.shrinkWithin(reader.read(0, sampling), MAX_TEXTURE_EDGE);
            } finally {
                reader.dispose();
            }
        }
    }
}
