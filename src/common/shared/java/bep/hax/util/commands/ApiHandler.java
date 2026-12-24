package bep.hax.util.commands;

import bep.hax.modules.Api2b2t;
import bep.hax.util.Lang;
import bep.hax.util.LogUtil;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import org.jetbrains.annotations.Nullable;

/**
 * HTTP client for api.2b2t.vc used by the 2b2t API commands.
 *
 * <p>Requests are serialised with a one second minimum delay, responses are cached for 30 seconds
 * (except the "not documented" 204 marker), and a failed request is retried up to three times.
 * A response body is read up to {@value #MAX_RESPONSE_BYTES} bytes and dropped above that.
 */
public class ApiHandler {
    public static final String API_2B2T_URL = "https://api.2b2t.vc";
    private static final String USER_AGENT = "Bephax/1.0";
    private static final long MIN_REQUEST_DELAY_MS = 1000L;
    private static final long CACHE_DURATION_MS = 30000L;
    private static final long REQUEST_TIMEOUT_SECONDS = 30L;
    private static final long BODY_READ_TIMEOUT_SECONDS = 30L;
    private static final long INITIAL_RETRY_DELAY_MS = 2000L;
    private static final int MAX_RETRIES = 3;
    private static final int MAX_RESPONSE_BYTES = 1048576;
    private static final String NOT_DOCUMENTED = "204 Undocumented";
    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private static final Cache<String, String> responseCache = Caffeine.newBuilder()
        .expireAfterWrite(Duration.ofMillis(CACHE_DURATION_MS))
        .maximumSize(256L)
        .build();
    private static final ReentrantLock rateLimitLock = new ReentrantLock();
    private static long lastRequestTime = 0L;

    public ApiHandler() {
    }

    public static void sendResponse(String message) {
        Api2b2t.sendMessage(message);
    }

    public static void sendResponse(String message, String playerName) {
        Api2b2t.sendMessage(message, playerName);
    }

    public static void sendErrorResponse() {
        Api2b2t.sendError(Lang.tr("An error occurred, please try again later or check latest.log for more info."));
    }

    public static void sendRateLimitError() {
        Api2b2t.sendError(Lang.tr("\u00a7cAPI rate limit reached. Please wait a moment before trying again."));
    }

    public static void sendNotFoundResponse(String playerName) {
        Api2b2t.sendError(Lang.f("Player \u00a7c%s \u00a74not found.", playerName));
    }

    @Nullable
    public String fetchResponse(String requestString) {
        String cached = responseCache.getIfPresent(requestString);
        if (cached != null) {
            LogUtil.info("Using cached response for: " + requestString, "ApiHandler");
            return cached;
        }

        this.waitForRateLimit();

        String response = this.fetchWithRetry(requestString);
        if (response != null && !response.equals(NOT_DOCUMENTED)) {
            responseCache.put(requestString, response);
        }

        return response;
    }

    /** Blocks until at least {@link #MIN_REQUEST_DELAY_MS} has passed since the previous request. */
    private void waitForRateLimit() {
        rateLimitLock.lock();
        try {
            long timeSinceLastRequest = System.currentTimeMillis() - lastRequestTime;
            if (timeSinceLastRequest < MIN_REQUEST_DELAY_MS) {
                long sleepTime = MIN_REQUEST_DELAY_MS - timeSinceLastRequest;
                LogUtil.info("Rate limiting: waiting " + sleepTime + "ms", "ApiHandler");
                Thread.sleep(sleepTime);
            }

            lastRequestTime = System.currentTimeMillis();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            rateLimitLock.unlock();
        }
    }

    @Nullable
    private String fetchWithRetry(String requestString) {
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder()
                .uri(new URI(requestString))
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .GET()
                .timeout(Duration.ofSeconds(REQUEST_TIMEOUT_SECONDS))
                .build();
        } catch (URISyntaxException e) {
            sendErrorResponse();
            LogUtil.error(e.toString(), "ApiHandler");
            return null;
        }

        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try {
                HttpResponse<InputStream> response = CLIENT.sendAsync(request, BodyHandlers.ofInputStream()).get();
                return this.handleResponse(response);
            } catch (Exception e) {
                if (attempt >= MAX_RETRIES) {
                    sendErrorResponse();
                    LogUtil.error(e.toString(), "ApiHandler");
                    return null;
                }

                LogUtil.warn("Request failed, retrying... (" + attempt + "/" + MAX_RETRIES + "): " + e.getMessage(), "ApiHandler");
                try {
                    Thread.sleep(INITIAL_RETRY_DELAY_MS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    sendErrorResponse();
                    return null;
                }
            }
        }

        return null;
    }

    @Nullable
    private String handleResponse(HttpResponse<InputStream> response) throws IOException {
        int status = response.statusCode();
        String responseBody = "";

        try (InputStream in = response.body()) {
            // 204 carries no body and 429 is not retried: do not spend up to 30 s reading either.
            if (status != 204 && status != 429) {
                responseBody = this.readBody(in);
                if (responseBody == null) {
                    return null;
                }
            }
        }

        return switch (status) {
            case 200 -> responseBody;
            case 204 -> NOT_DOCUMENTED;
            case 429 -> {
                sendRateLimitError();
                LogUtil.warn("Rate limited (429). Not retrying to avoid making it worse.", "ApiHandler");
                yield null;
            }
            default -> {
                sendErrorResponse();
                LogUtil.warn(
                    "Received unexpected response from api.2b2t.vc: \"" + status + " - " + responseBody + "\"",
                    "ApiHandler"
                );
                yield null;
            }
        };
    }

    /**
     * Reads the body up to {@link #MAX_RESPONSE_BYTES}, closing the stream after
     * {@link #BODY_READ_TIMEOUT_SECONDS} if a server stalls mid-body. Returns null (after toasting and
     * logging) when the body is larger than the cap.
     */
    @Nullable
    private String readBody(InputStream in) throws IOException {
        CompletableFuture<Void> deadline = CompletableFuture.runAsync(() -> {
            try {
                in.close();
            } catch (IOException ignored) {
            }
        }, CompletableFuture.delayedExecutor(BODY_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS));

        try {
            byte[] data = in.readNBytes(MAX_RESPONSE_BYTES + 1);
            if (data.length <= MAX_RESPONSE_BYTES) {
                return new String(data, StandardCharsets.UTF_8);
            }

            LogUtil.warn("api.2b2t.vc response exceeds " + MAX_RESPONSE_BYTES + " bytes, dropped", "ApiHandler");
            sendErrorResponse();
            return null;
        } finally {
            deadline.cancel(false);
        }
    }
}
