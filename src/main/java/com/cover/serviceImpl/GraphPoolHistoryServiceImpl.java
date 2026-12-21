package com.cover.serviceImpl;

import com.cover.config.ApplicationConfig;
import com.cover.entity.GraphImportProgress;
import com.cover.entity.PoolCatalog;
import com.cover.config.DatabaseSession;



import com.cover.service.PoolHistoryService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameter;
import org.web3j.protocol.http.HttpService;

/** Imports the pool directory at a fixed, finalized BSC block using The Graph. */
public final class GraphPoolHistoryServiceImpl implements PoolHistoryService {
    private final long chainId;
    private final String factory;
    private final String subgraphId;
    private final String rpcUrl;
    private final int pageSize;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    private final PoolCatalogStore catalog = new PoolCatalogStore();

    public GraphPoolHistoryServiceImpl(long chainId, String factory, String subgraphId, String rpcUrl, int pageSize) {
        if (pageSize < 1 || pageSize > 1000 || !subgraphId.matches("[A-Za-z0-9]+")) {
            throw new IllegalArgumentException("Invalid Graph history configuration");
        }
        this.chainId = chainId;
        this.factory = factory.toLowerCase(Locale.ROOT);
        this.subgraphId = subgraphId;
        this.rpcUrl = rpcUrl;
        this.pageSize = pageSize;
    }

    @Override
    public void replay() throws Exception {
        var config = ApplicationConfig.section("thegraph");
        String apiKey = ApplicationConfig.requiredString(config, "thegraph", "api-key");
        JsonNode latest = query(apiKey, "{ _meta { deployment block { number hash } hasIndexingErrors } }").path("_meta");
        validateMeta(latest);
        long indexed = number(latest.path("block"), "number");
        long finalized = readFinalizedHeight();
        long target = Math.min(indexed, finalized);

        try (var db = DatabaseSession.open()) {
            new PoolStore().initialize(db);
            new LiquidityStore().initialize(db);
            GraphImportProgress progress = catalog.findProgress(db, chainId, factory, subgraphId);
            if (progress == null || progress.isCompleted() && progress.getSnapshotBlock() < target) {
                progress = snapshot(apiKey, target);
                catalog.begin(db, progress);
            } else if (progress.isCompleted()) {
                System.out.printf("Graph pool catalog already complete at block %d, pools=%d%n",
                        progress.getSnapshotBlock(), progress.getLoadedCount());
                return;
            } else {
                if (progress.getSnapshotBlock() > target) {
                    throw new IOException("Saved Graph snapshot is ahead of the available finalized height");
                }
                // Resume against the same deployment and canonical finalized block.
                GraphImportProgress actual = snapshot(apiKey, progress.getSnapshotBlock());
                if (!actual.getSnapshotHash().equalsIgnoreCase(progress.getSnapshotHash())
                        || !actual.getDeployment().equals(progress.getDeployment())
                        || actual.getExpectedCount() != progress.getExpectedCount()) {
                    throw new IOException("Graph snapshot changed; refusing to resume against different indexed data");
                }
            }
            System.out.printf("Graph BSC pools: snapshot=%d, imported=%d/%d, last=%s%n",
                    progress.getSnapshotBlock(), progress.getLoadedCount(), progress.getExpectedCount(), progress.getLastPool());
            while (!Thread.currentThread().isInterrupted() && !progress.isCompleted()) {
                List<PoolCatalog> pools = page(apiKey, progress);
                long loaded = progress.getLoadedCount() + pools.size();
                boolean completed = pools.isEmpty();
                if (loaded > progress.getExpectedCount() || completed && loaded != progress.getExpectedCount()) {
                    throw new IOException("Graph poolCount mismatch: expected " + progress.getExpectedCount()
                            + ", paginated " + loaded + "; catalog may be incomplete");
                }
                String last = completed ? progress.getLastPool() : pools.get(pools.size() - 1).getPool();
                var next = new GraphImportProgress(progress.getId(), chainId, factory, subgraphId, progress.getDeployment(),
                        progress.getSnapshotBlock(), progress.getSnapshotHash(), last, loaded,
                        progress.getExpectedCount(), completed, null, null);
                catalog.savePage(db, progress, next, pools);
                progress = next;
                System.out.printf("Graph committed %d pools, total=%d/%d%n", pools.size(),
                        progress.getLoadedCount(), progress.getExpectedCount());
            }
            if (progress.isCompleted()) {
                System.out.printf("Graph pool catalog complete at block %d: %d pools%n",
                        progress.getSnapshotBlock(), progress.getLoadedCount());
            }
        }
    }

    private GraphImportProgress snapshot(String apiKey, long block) throws IOException, InterruptedException {
        JsonNode data = query(apiKey, """
                {
                  _meta(block: {number: %d}) { deployment block { number hash } hasIndexingErrors }
                  factories(first: 2, block: {number: %d}) { id poolCount }
                }
                """.formatted(block, block));
        JsonNode meta = data.path("_meta");
        validateMeta(meta);
        if (number(meta.path("block"), "number") != block) throw new IOException("Graph returned the wrong snapshot height");
        JsonNode factories = data.path("factories");
        if (!factories.isArray() || factories.size() != 1
                || !factory.equals(address(factories.get(0), "id"))) {
            throw new IOException("Graph subgraph does not identify the configured BSC Uniswap V3 Factory");
        }
        String canonicalHash = readCanonicalHash(block);
        verifyGraphHash(meta.path("block"), canonicalHash);
        return new GraphImportProgress(null, chainId, factory, subgraphId, text(meta, "deployment"),
                block, canonicalHash, "", 0,
                number(factories.get(0), "poolCount"), false, null, null);
    }

    private List<PoolCatalog> page(String apiKey, GraphImportProgress progress) throws IOException, InterruptedException {
        String cursor = progress.getLastPool().isEmpty() ? "" : ", where: {id_gt: \"" + progress.getLastPool() + "\"}";
        JsonNode data = query(apiKey, """
                {
                  _meta(block: {number: %d}) { deployment block { number hash } hasIndexingErrors }
                  pools(first: %d, orderBy: id, orderDirection: asc, block: {number: %d}%s) {
                    id token0 { id } token1 { id } feeTier createdAtBlockNumber
                  }
                }
                """.formatted(progress.getSnapshotBlock(), pageSize, progress.getSnapshotBlock(), cursor));
        JsonNode meta = data.path("_meta");
        validateMeta(meta);
        if (number(meta.path("block"), "number") != progress.getSnapshotBlock()
                || !progress.getDeployment().equals(text(meta, "deployment"))) {
            throw new IOException("Graph page does not belong to the saved snapshot");
        }
        verifyGraphHash(meta.path("block"), progress.getSnapshotHash());
        JsonNode result = data.path("pools");
        if (!result.isArray() || result.size() > pageSize) throw new IOException("Invalid Graph pools response");
        List<PoolCatalog> pools = new ArrayList<>();
        String last = progress.getLastPool();
        for (JsonNode row : result) {
            String pool = address(row, "id");
            long created = number(row, "createdAtBlockNumber");
            long fee = number(row, "feeTier");
            if (pool.compareTo(last) <= 0 || created > progress.getSnapshotBlock() || fee > 0xffffffL) {
                throw new IOException("Graph pool page contains invalid or unordered entries");
            }
            pools.add(new PoolCatalog(null, chainId, factory, pool, address(row.path("token0"), "id"),
                    address(row.path("token1"), "id"), (int) fee, created, null, "THE_GRAPH", null, null));
            last = pool;
        }
        return pools;
    }

    private long readFinalizedHeight() throws IOException {
        Web3j rpc = Web3j.build(new HttpService(rpcUrl));
        try {
            var id = rpc.ethChainId().send();
            if (id.hasError() || id.getChainId().longValueExact() != chainId) throw new IOException("Wrong RPC chain");
            var response = rpc.ethGetBlockByNumber(() -> "finalized", false).send();
            if (response.hasError() || response.getBlock() == null) throw new IOException("Could not get finalized BSC block");
            return response.getBlock().getNumber().longValueExact();
        } finally {
            rpc.shutdown();
        }
    }

    private String readCanonicalHash(long height) throws IOException {
        Web3j rpc = Web3j.build(new HttpService(rpcUrl));
        try {
            var response = rpc.ethGetBlockByNumber(
                    DefaultBlockParameter.valueOf(BigInteger.valueOf(height)), false).send();
            var block = response.getBlock();
            if (response.hasError() || block == null || block.getNumber().longValueExact() != height
                    || block.getHash() == null || !block.getHash().matches("(?i)0x[0-9a-f]{64}")) {
                throw new IOException("Could not read canonical BSC block hash at height " + height);
            }
            return block.getHash().toLowerCase(Locale.ROOT);
        } finally {
            rpc.shutdown();
        }
    }

    // Graph Node can omit the hash for a historical query pinned by number.
    // The stored hash comes from the finalized BSC RPC block instead.
    private static void verifyGraphHash(JsonNode graphBlock, String canonicalHash) throws IOException {
        JsonNode hash = graphBlock.path("hash");
        if (hash.isNull() || hash.isMissingNode()) return;
        if (!canonicalHash.equalsIgnoreCase(hex(graphBlock, "hash", 64))) {
            throw new IOException("Graph snapshot hash differs from the finalized BSC block");
        }
    }

    private JsonNode query(String apiKey, String query) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(
                        "https://gateway.thegraph.com/api/subgraphs/id/" + subgraphId))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(45))
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("query", query))))
                .build();
        for (int attempt = 1; ; attempt++) {
            HttpResponse<String> response;
            try {
                response = client.send(request, HttpResponse.BodyHandlers.ofString());
            } catch (IOException e) {
                if (attempt >= 5) throw e;
                Thread.sleep(1_000L * attempt);
                continue;
            }
            int status = response.statusCode();
            if (status == 429 || status == 502 || status == 503 || status == 504) {
                if (attempt >= 5) throw new IOException("Graph HTTP " + status);
                long seconds = response.headers().firstValueAsLong("Retry-After").orElse(attempt * 2L);
                Thread.sleep(Math.max(1, seconds) * 1_000L);
                continue;
            }
            if (status != 200) throw new IOException("Graph HTTP " + status + "; check API key and plan");
            JsonNode result = json.readTree(response.body());
            if (result == null || result.has("errors") && !result.path("errors").isEmpty()
                    || !result.path("data").isObject()) {
                throw new IOException("Graph query failed: " + (result == null ? "empty response" : result.path("errors")));
            }
            return result.get("data");
        }
    }

    private static void validateMeta(JsonNode meta) throws IOException {
        if (!meta.isObject() || !meta.path("hasIndexingErrors").isBoolean()
                || meta.path("hasIndexingErrors").asBoolean()) throw new IOException("Graph indexing status is unhealthy");
    }

    private static String text(JsonNode node, String field) throws IOException {
        JsonNode value = node.path(field);
        if (!value.isTextual() || value.asText().isBlank()) throw new IOException("Invalid Graph field: " + field);
        return value.asText();
    }

    private static String hex(JsonNode node, String field, int digits) throws IOException {
        String value = text(node, field);
        if (!value.matches("(?i)0x[0-9a-f]{" + digits + "}")) throw new IOException("Invalid Graph " + field);
        return value.toLowerCase(Locale.ROOT);
    }

    private static String address(JsonNode node, String field) throws IOException {
        return hex(node, field, 40);
    }

    private static long number(JsonNode node, String field) throws IOException {
        String value = node.path(field).asText();
        try {
            long number = Long.parseLong(value);
            if (number >= 0) return number;
        } catch (NumberFormatException ignored) {
            // The Graph encodes BigInt fields as decimal strings.
        }
        throw new IOException("Invalid Graph integer field: " + field);
    }
}
