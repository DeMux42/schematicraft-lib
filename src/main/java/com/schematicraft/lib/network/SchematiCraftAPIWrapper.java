package com.schematicraft.lib.network;

import com.schematicraft.api.SchematiCraftAPI;
import com.schematicraft.lib.client.ClientAccount;
import com.schematicraft.lib.config.ModConfig;
import com.schematicraft.lib.core.ApiFailure;
import com.schematicraft.lib.core.ApiJsonParser;
import com.schematicraft.lib.core.IngameDownload;
import com.schematicraft.lib.core.LibraryState;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SchematiCraftAPIWrapper {
    private static final SchematiCraftAPIWrapper INSTANCE = new SchematiCraftAPIWrapper();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_FEEDBACK_LENGTH = 1000;

    private static final java.time.Duration CONNECT_TIMEOUT = java.time.Duration.ofSeconds(10);
    private static final java.time.Duration REQUEST_TIMEOUT = java.time.Duration.ofSeconds(30);
    private static final java.time.Duration DOWNLOAD_TIMEOUT = java.time.Duration.ofMinutes(2);

    private static final java.net.http.HttpClient HTTP_CLIENT = java.net.http.HttpClient.newBuilder()
            .version(java.net.http.HttpClient.Version.HTTP_1_1)
            .connectTimeout(CONNECT_TIMEOUT)
            .build();

    private final ExecutorService executor = Executors.newFixedThreadPool(3, r -> {
        Thread t = new Thread(r, "Schematicraft-API");
        t.setDaemon(true);
        return t;
    });

    private String clientIdentifier = "schematicraft/unknown";

    private SchematiCraftAPIWrapper() {}
    public static SchematiCraftAPIWrapper get() { return INSTANCE; }

    public void setClientIdentifier(String id) { this.clientIdentifier = id; }

    public SchematiCraftAPI createClient() {
        return createClient(ModConfig.getApiKey());
    }

    private SchematiCraftAPI createClient(String apiKey) {
        return new SchematiCraftAPI(apiKey, ModConfig.getServerUrl(), clientIdentifier);
    }

    public ExecutorService getExecutor() { return executor; }

    public CompletableFuture<Boolean> uploadFile(
            Path file, String title, String description, String minecraftVersion,
            String loader, String bundleId, List<Path> images) {
        SchematiCraftAPI client = createClient();
        return runAsync(() -> {
            if (file == null || !Files.isRegularFile(file)) {
                throw new IllegalStateException("Upload file is no longer available");
            }
            String response = client.upload(
                    file, title, description, minecraftVersion, loader, null,
                    false, bundleId, images);
            LibraryState.get().invalidateLibrary();
            return response != null && response.contains("\"isDuplicate\":true");
        });
    }

    public CompletableFuture<String> checkKey(String candidate) {
        SchematiCraftAPI client = createClient(candidate);
        return runAsync(() -> ApiJsonParser.parseStatusTier(client.getStatus()));
    }

    public CompletableFuture<Void> loadLibrary() {
        LibraryState state = LibraryState.get();
        long ticket = state.beginLoad();
        long session = ClientAccount.session().generation();
        SchematiCraftAPI client = createClient();
        long start = System.currentTimeMillis();

        return runAsync(() -> ApiJsonParser.parseLibrary(client.getLibrary()))
                .handleAsync((data, ex) -> {
                    long elapsed = System.currentTimeMillis() - start;
                    if (ex == null) {
                        state.completeLoad(ticket, data.bundles(), data.unbundled());
                        LOGGER.info("[perf] library total: {}ms, bundles: {}, unbundled: {}",
                                elapsed, data.bundles().size(), data.unbundled().size());
                        return null;
                    }
                    ApiFailure failure = ApiFailure.of(ex);
                    LOGGER.info("[perf] library FAILED after {}ms: {}", elapsed, failure.message());
                    if (!state.failLoad(ticket, failure.message())) return null;
                    rejectInvalidKey(session, failure);
                    throw new CompletionException(ex);
                }, Minecraft.getInstance());
    }

    public void rejectInvalidKey(long session, ApiFailure failure) {
        if (failure.kind() != ApiFailure.Kind.INVALID_KEY) return;
        if (ClientAccount.session().reject(session)) {
            LOGGER.warn("API key rejected, clearing key");
        }
    }

    public CompletableFuture<Void> refreshLibrary() {
        LibraryState.get().invalidateLibrary();
        return loadLibrary();
    }

    public static final int DISCOVER_PAGE_SIZE = 24;

    public CompletableFuture<ApiJsonParser.SearchPage> searchPublic(
            String query, int page, String sort) {
        String apiKey = ModConfig.getApiKey();
        return runAsync(() -> {
            StringBuilder url = new StringBuilder(ModConfig.getServerUrl())
                    .append("/api/ingame/v1/search?page=").append(Math.max(1, page))
                    .append("&limit=").append(DISCOVER_PAGE_SIZE);
            if (query != null && !query.isBlank()) {
                url.append("&query=").append(urlEncode(query));
            }
            if (sort != null && !sort.isBlank()) {
                url.append("&sort=").append(urlEncode(sort));
            }

            long t0 = System.currentTimeMillis();
            String json = httpGet(url.toString(), apiKey);
            var parsed = ApiJsonParser.parseSearchPage(json);
            LOGGER.info("[discover] page {} sort {} query '{}': {} results, hasMore {}, {}ms",
                    page, sort, query, parsed.results().size(), parsed.hasMore(),
                    System.currentTimeMillis() - t0);
            return parsed;
        });
    }

    private static String urlEncode(String value) {
        return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static void requireDownloadTarget(String format, String targetEditor) {
        if (format == null || format.isBlank()
                || targetEditor == null || targetEditor.isBlank()) {
            throw new IllegalArgumentException(
                    "Download target must declare a format and editor");
        }
    }

    public CompletableFuture<SchematiCraftAPI.DownloadResult> downloadSchematic(
            String schematicId, String format, String targetEditor, boolean confirm) {
        return download(schematicId, format, targetEditor, null, confirm);
    }

    @javax.annotation.Nullable
    private static String gameRelease() {
        return IngameDownload.release(
                net.minecraft.SharedConstants.getCurrentVersion().getName());
    }

    private CompletableFuture<SchematiCraftAPI.DownloadResult> download(
            String schematicId, String format, String targetEditor,
            @javax.annotation.Nullable String paletteId, boolean confirm) {
        String apiKey = ModConfig.getApiKey();
        return CompletableFuture.supplyAsync(() -> {
            try {
                requireDownloadTarget(format, targetEditor);
                long t0 = System.currentTimeMillis();
                String url = ModConfig.getServerUrl() + "/api/ingame/v1/schematics/"
                        + urlEncode(schematicId) + "/download?"
                        + IngameDownload.query(format, targetEditor, gameRelease(),
                                paletteId, confirm);

                java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder()
                        .uri(java.net.URI.create(url))
                        .timeout(DOWNLOAD_TIMEOUT)
                        .header("Authorization", "Bearer " + apiKey)
                        .header("X-Schematicraft-Client", clientIdentifier)
                        .GET().build();

                java.nio.file.Path tempFile = java.nio.file.Files.createTempFile(
                        paletteId != null ? "schematicraft_pal_" : "schematicraft_dl_",
                        "." + format);
                final java.net.http.HttpResponse<java.nio.file.Path> response;
                try {
                    response = HTTP_CLIENT.send(
                            request, java.net.http.HttpResponse.BodyHandlers.ofFile(tempFile));
                } catch (Exception sendFailure) {
                    java.nio.file.Files.deleteIfExists(tempFile);
                    throw sendFailure;
                }

                int status = response.statusCode();
                if (status >= 400) {
                    String body = readError(tempFile);
                    java.nio.file.Files.deleteIfExists(tempFile);
                    IngameDownload.Loss loss = IngameDownload.parseConfirmLoss(status, body);
                    if (loss != null) throw new IngameDownload.ConfirmLoss(loss);
                    throw new RuntimeException(IngameDownload.failure(status, body));
                }

                String downloadId = response.headers().firstValue("X-Download-Id").orElse(null);
                long size = java.nio.file.Files.size(tempFile);
                LOGGER.info("[perf] download HTTP: {}ms, file: {} bytes, format: {}, palette: {}",
                        System.currentTimeMillis() - t0, size, format, paletteId);
                return new SchematiCraftAPI.DownloadResult(downloadId, tempFile, null);
            } catch (IngameDownload.ConfirmLoss e) {
                throw e;
            } catch (Exception e) {
                LOGGER.error("Download failed for {}: {}", schematicId, e.getMessage());
                throw e instanceof RuntimeException r ? r : new RuntimeException(e);
            }
        }, executor);
    }

    private static String readError(java.nio.file.Path file) {
        try (var in = java.nio.file.Files.newInputStream(file)) {
            return new String(in.readNBytes(IngameDownload.MAX_ERROR_BYTES),
                    java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    public CompletableFuture<String> createBundle(String name, String description) {
        SchematiCraftAPI client = createClient();
        return runAsync(() -> client.createBundle(name, description));
    }

    public void submitSuccessFeedback(String downloadId) {
        if (downloadId == null) return;
        SchematiCraftAPI client = createClient();
        executor.submit(() -> {
            try {
                client.submitFeedback(downloadId, "worked", null, null,
                        null, null, null);
                LOGGER.info("Feedback submitted: worked for download {}", downloadId);
            } catch (Exception e) {
                LOGGER.debug("Feedback submission failed: {}", e.getMessage());
            }
        });
    }

    public void submitFailureFeedback(String downloadId, String issueCategory, String errorDetails) {
        if (downloadId == null) return;
        SchematiCraftAPI client = createClient();
        executor.submit(() -> {
            try {
                String notes = errorDetails;
                if (notes != null && notes.length() > MAX_FEEDBACK_LENGTH) notes = notes.substring(0, MAX_FEEDBACK_LENGTH);
                client.submitFeedback(downloadId, "didnt_work", issueCategory, notes,
                        null, null, null);
                LOGGER.info("Feedback submitted: didnt_work ({}) for download {}", issueCategory, downloadId);
            } catch (Exception e) {
                LOGGER.debug("Feedback submission failed: {}", e.getMessage());
            }
        });
    }

    public <T> CompletableFuture<T> runAsync(CheckedSupplier<T> supplier) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return supplier.get();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, executor);
    }

    public CompletableFuture<java.util.List<com.schematicraft.lib.core.PaletteEntry>> loadPalettes(String schematicId) {
        String apiKey = ModConfig.getApiKey();
        return runAsync(() -> {
            String url = ModConfig.getServerUrl() + "/api/ingame/v1/palettes"
                    + (schematicId != null ? "?schematicId=" + schematicId : "");
            LOGGER.info("[palette] GET {}", url);
            try {
                String json = httpGet(url, apiKey);
                LOGGER.info("[palette] response: {} chars", json.length());
                var result = ApiJsonParser.parsePalettes(json);
                LOGGER.info("[palette] parsed {} palettes", result.size());
                return result;
            } catch (Exception e) {
                LOGGER.error("[palette] request failed: {}", e.getMessage(), e);
                throw e;
            }
        });
    }

    public CompletableFuture<SchematiCraftAPI.DownloadResult> downloadSchematicWithPalette(
            String schematicId, String paletteId, String format, String targetEditor) {
        return download(schematicId, format, targetEditor, paletteId, false);
    }

    private String httpGet(String url, String apiKey) throws Exception {
        var request = java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Authorization", "Bearer " + apiKey)
                .header("X-Schematicraft-Client", clientIdentifier)
                .GET().build();
        var response = HTTP_CLIENT.send(
                request, java.net.http.HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 400) {
            throw new ApiFailure.HttpStatus(response.statusCode(), truncate(response.body()));
        }
        return response.body();
    }

    private String httpPost(String url, String jsonBody) throws Exception {
        var request = java.net.http.HttpRequest.newBuilder()
                .uri(java.net.URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Authorization", "Bearer " + ModConfig.getApiKey())
                .header("Content-Type", "application/json")
                .header("X-Schematicraft-Client", clientIdentifier)
                .POST(java.net.http.HttpRequest.BodyPublishers.ofString(jsonBody)).build();
        var response = HTTP_CLIENT.send(
                request, java.net.http.HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 400) {
            throw new RuntimeException("HTTP " + response.statusCode() + ": " + truncate(response.body()));
        }
        return response.body();
    }

    private static final int MAX_ERROR_CHARS = 500;

    private static String truncate(String body) {
        if (body == null) {
            return "";
        }
        String single = body.replaceAll("\\s+", " ").trim();
        return single.length() <= MAX_ERROR_CHARS
                ? single
                : single.substring(0, MAX_ERROR_CHARS) + "\u2026";
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r");
    }

    public static String rootMessage(Throwable ex) {
        return ApiFailure.rootMessage(ex);
    }

    @FunctionalInterface
    public interface CheckedSupplier<T> {
        T get() throws Exception;
    }
}
