package com.cover.serviceImpl;

import com.cover.entity.FactoryScanProgress;
import com.cover.entity.PoolCreated;
import com.cover.mapper.DatabaseConnection;
import com.cover.mapper.PoolMapper;
import com.cover.service.PoolHistoryService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Replays finalized PoolCreated logs using SQD Portal's bounded JSONL queries. */
public final class SqdPoolHistoryServiceImpl implements PoolHistoryService {
    private final long chainId;
    private final String factory;
    private final long startBlock;
    private final String portalUrl;
    private final int blocksPerQuery;
    private final PoolMapper mapper = new PoolMapper();
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20)).build();

    public SqdPoolHistoryServiceImpl(long chainId, String factory, long startBlock,
                                     String portalUrl, int blocksPerQuery) {
        if (chainId != 56 || startBlock < 0 || blocksPerQuery <= 0) {
            throw new IllegalArgumentException("Invalid BSC history configuration");
        }
        this.chainId = chainId;
        this.factory = factory.toLowerCase(Locale.ROOT);
        this.startBlock = startBlock;
        this.portalUrl = portalUrl;
        this.blocksPerQuery = blocksPerQuery;
    }

    @Override
    public void replay() throws Exception {
        // Pin the end height once, so a historical run has a definite completion point.
        long finalized = requiredLong(json.readTree(send(request("/finalized-head").GET().build())), "number");
        try (var db = DatabaseConnection.open()) {
            mapper.initialize(db);
            long next = mapper.findProgress(db, chainId, factory, startBlock).nextBlock();
            long totalEvents = 0;
            System.out.printf("SQD BSC PoolCreated: start=%d, next=%d, finalized=%d%n", startBlock, next, finalized);
            while (next <= finalized && !Thread.currentThread().isInterrupted()) {
                long to = Math.min(next + blocksPerQuery - 1L, finalized);
                Batch batch = readBatch(next, to);
                mapper.save(db, new FactoryScanProgress(null, chainId, factory, startBlock, batch.nextBlock()), batch.pools());
                totalEvents += batch.pools().size();
                System.out.printf("SQD committed blocks %d..%d, PoolCreated=%d, totalThisRun=%d%n",
                        next, batch.nextBlock() - 1, batch.pools().size(), totalEvents);
                next = batch.nextBlock();
            }
            if (next > finalized) {
                System.out.printf("SQD history complete through block %d, PoolCreated=%d%n", finalized, totalEvents);
            }
        }
    }

    private Batch readBatch(long from, long to) throws IOException, InterruptedException {
        String body = json.writeValueAsString(Map.of(
                "type", "evm",
                "fromBlock", from,
                "toBlock", to,
                "fields", Map.of("block", Map.of("number", true, "hash", true),
                        "log", Map.of("address", true, "topics", true, "data", true,
                                "transactionHash", true, "logIndex", true)),
                "logs", List.of(Map.of("address", List.of(factory),
                        "topic0", List.of(EventDecoder.POOL_CREATED_TOPIC)))));
        String response = send(request("/finalized-stream")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build());
        List<PoolCreated> pools = new ArrayList<>();
        long last = from - 1;
        for (String line : response.split("\\R")) {
            if (line.isBlank()) continue;
            JsonNode block = json.readTree(line);
            JsonNode header = block.path("header");
            long number = requiredLong(header, "number");
            if (number <= last || number > to) {
                throw new IOException("SQD returned unordered or out-of-range block " + number);
            }
            String hash = requiredHex(header, "hash", 64);
            JsonNode logs = block.get("logs");
            if (logs != null && !logs.isArray()) throw new IOException("Invalid SQD logs at block " + number);
            if (logs != null) {
                for (JsonNode log : logs) pools.add(decode(number, hash, log));
            }
            last = number;
        }
        // A clean, empty 200 response for a bounded query means there were no matches.
        // Otherwise, a response may cover only part of the requested range.
        return new Batch(last < from ? to + 1 : last + 1, pools);
    }

    private PoolCreated decode(long number, String hash, JsonNode log) throws IOException {
        String address = requiredHex(log, "address", 40);
        String txHash = requiredHex(log, "transactionHash", 64);
        long logIndex = requiredLong(log, "logIndex");
        JsonNode topicNodes = log.path("topics");
        if (!factory.equalsIgnoreCase(address) || !topicNodes.isArray() || topicNodes.size() != 4) {
            throw new IOException("Unexpected SQD PoolCreated log at block " + number);
        }
        List<String> topics = new ArrayList<>();
        for (JsonNode topic : topicNodes) {
            if (!topic.isTextual() || !topic.asText().matches("(?i)0x[0-9a-f]{64}")) {
                throw new IOException("Invalid SQD topic at block " + number);
            }
            topics.add(topic.asText());
        }
        if (!EventDecoder.POOL_CREATED_TOPIC.equalsIgnoreCase(topics.get(0))) {
            throw new IOException("Unexpected SQD event signature at block " + number);
        }
        String data = requiredHex(log, "data", 128);
        return EventDecoder.decodePoolCreated(chainId, factory, number, hash, txHash, logIndex, topics, data);
    }

    private HttpRequest.Builder request(String suffix) {
        return HttpRequest.newBuilder(URI.create(portalUrl + suffix))
                .timeout(Duration.ofMinutes(2))
                .header("User-Agent", "token-intelligence/1.0");
    }

    private String send(HttpRequest request) throws IOException, InterruptedException {
        long backoffSeconds = 10;
        while (true) {
            try {
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();
                if (status == 200) return response.body();
                if (status == 204 || status == 429 || status == 529 || status == 502
                        || status == 503 || status == 504) {
                    long retryAfter = response.headers().firstValueAsLong("Retry-After").orElse(backoffSeconds);
                    long delay = Math.max(1, retryAfter);
                    System.err.printf("SQD HTTP %d; retrying in %ds. %s%n", status, delay, response.body());
                    Thread.sleep(Duration.ofSeconds(delay).toMillis());
                    backoffSeconds = Math.min(60, backoffSeconds * 2);
                    continue;
                }
                throw new IllegalStateException("SQD HTTP " + status + ": " + response.body());
            } catch (IOException e) {
                System.err.printf("SQD connection error; retrying in %ds. %s%n", backoffSeconds, e.getMessage());
                Thread.sleep(Duration.ofSeconds(backoffSeconds).toMillis());
                backoffSeconds = Math.min(60, backoffSeconds * 2);
            }
        }
    }

    private static long requiredLong(JsonNode object, String field) throws IOException {
        JsonNode value = object.path(field);
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < 0) {
            throw new IOException("Invalid SQD integer field: " + field);
        }
        return value.longValue();
    }

    private static String requiredHex(JsonNode object, String field, int digits) throws IOException {
        JsonNode value = object.path(field);
        if (!value.isTextual() || !value.asText().matches("(?i)0x[0-9a-f]{" + digits + "}")) {
            throw new IOException("Invalid SQD hex field: " + field);
        }
        return value.asText();
    }

    private record Batch(long nextBlock, List<PoolCreated> pools) {}
}
