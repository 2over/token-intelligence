package com.cover.serviceImpl;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.web3j.protocol.core.methods.response.Log;

import java.io.IOException;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/** A single JSON-RPC socket carrying log and newHeads subscriptions. */
final class BscWebSocketClient implements WebSocket.Listener, AutoCloseable {
    private final ObjectMapper json = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private final Map<Integer, CompletableFuture<JsonNode>> replies = new ConcurrentHashMap<>();
    private final AtomicReference<Throwable> failure = new AtomicReference<>();
    private final Consumer<Log> logConsumer;
    private final StringBuilder message = new StringBuilder();
    private volatile long lastMessage = System.nanoTime();
    private WebSocket socket;
    private volatile String logSubscription;
    private volatile String headSubscription;
    private volatile long latestHead = -1;

    private BscWebSocketClient(Consumer<Log> logConsumer) {
        this.logConsumer = logConsumer;
    }

    static BscWebSocketClient connect(HttpClient http, String url, long chainId, List<String> topics,
                                      Consumer<Log> logConsumer) throws IOException, InterruptedException {
        BscWebSocketClient client = new BscWebSocketClient(logConsumer);
        try {
            client.socket = await(http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(15))
                    .buildAsync(URI.create(url), client));
            String chain = client.request(1, "eth_chainId", List.of()).asText();
            if (!chain.matches("(?i)0x[0-9a-f]+")
                    || new BigInteger(chain.substring(2), 16).longValueExact() != chainId) {
                throw new IOException("WebSocket endpoint is not on chain " + chainId);
            }
            client.logSubscription = client.request(2, "eth_subscribe", List.of(
                    "logs", Map.of("topics", List.of(topics)))).asText();
            client.headSubscription = client.request(3, "eth_subscribe", List.of("newHeads")).asText();
            if (client.logSubscription.isBlank() || client.headSubscription.isBlank()) {
                throw new IOException("Missing subscription ID");
            }
            return client;
        } catch (IOException | InterruptedException | RuntimeException e) {
            client.close();
            throw e;
        }
    }

    private JsonNode request(int id, String method, List<?> params) throws IOException, InterruptedException {
        CompletableFuture<JsonNode> reply = new CompletableFuture<>();
        replies.put(id, reply);
        try {
            String body = json.writeValueAsString(Map.of("jsonrpc", "2.0", "id", id,
                    "method", method, "params", params));
            await(socket.sendText(body, true));
            JsonNode response = await(reply);
            if (response.hasNonNull("error") || !response.hasNonNull("result")) {
                throw new IOException(method + " failed: " + response.path("error"));
            }
            return response.get("result");
        } finally {
            replies.remove(id);
        }
    }

    private static <T> T await(CompletableFuture<T> future) throws IOException, InterruptedException {
        try {
            return future.get(20, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException e) {
            future.cancel(true);
            throw new IOException("WebSocket request failed or timed out", e);
        }
    }

    @Override
    public void onOpen(WebSocket webSocket) {
        webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        try {
            message.append(data);
            if (last) {
                JsonNode value = json.readTree(message.toString());
                message.setLength(0);
                lastMessage = System.nanoTime();
                if (value.has("id")) {
                    CompletableFuture<JsonNode> reply = replies.get(value.path("id").asInt());
                    if (reply != null) reply.complete(value);
                } else if ("eth_subscription".equals(value.path("method").asText())) {
                    JsonNode params = value.path("params");
                    if (logSubscription != null && logSubscription.equals(params.path("subscription").asText())) {
                        logConsumer.accept(json.treeToValue(params.path("result"), Log.class));
                    } else if (headSubscription != null
                            && headSubscription.equals(params.path("subscription").asText())) {
                        String number = params.path("result").path("number").asText();
                        if (!number.matches("(?i)0x[0-9a-f]+")) throw new IOException("Invalid newHeads block number");
                        latestHead = new BigInteger(number.substring(2), 16).longValueExact();
                        System.out.printf("[BSC 共享][WS HEAD 新区块] 最新接收区块高度=%d%n", latestHead);
                    }
                }
            }
        } catch (Exception e) {
            fail(e);
        } finally {
            if (failure.get() == null) webSocket.request(1);
        }
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        fail(new IOException("WebSocket closed: " + statusCode + " " + reason));
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        fail(error);
    }

    void checkConnection() throws IOException {
        Throwable error = failure.get();
        if (error != null) throw new IOException("WebSocket disconnected", error);
        if (System.nanoTime() - lastMessage > Duration.ofSeconds(45).toNanos()) {
            throw new IOException("No WebSocket notifications for 45 seconds");
        }
    }

    long latestHead() {
        return latestHead;
    }

    private void fail(Throwable error) {
        failure.compareAndSet(null, error);
        replies.values().forEach(reply -> reply.completeExceptionally(error));
    }

    @Override
    public void close() {
        if (socket != null) socket.abort();
    }
}
