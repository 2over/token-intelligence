package com.cover.serviceImpl;

import com.cover.config.DatabaseSession;
import com.cover.entity.LiquidityValuation;
import com.cover.entity.LiquidityValuationTask;
import com.cover.mapper.LiquidityValuationMapper;
import com.cover.service.LiquidityValuationService;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameter;
import org.web3j.protocol.http.HttpService;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/** Values confirmed Mint/Burn amounts at historical external token prices. */
public final class LiquidityUsdServiceImpl implements LiquidityValuationService {
    private static final BigDecimal MIN_CONFIDENCE = new BigDecimal("0.90");
    private static final long MAX_PRICE_AGE_SECONDS = 1_800;
    private static final int EVENT_WINDOW = 2_000;
    private static final int BATCH_SIZE = 20;
    private long lastEventId;
    private long lastRecheck = System.nanoTime();
    private final String rpcUrl;
    private final String factory;
    private final ObjectMapper json = new ObjectMapper()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final Map<String, Long> timestamps = boundedCache();
    private final Map<String, JsonNode> prices = boundedCache();
    private Thread worker;
    private volatile boolean running;

    public LiquidityUsdServiceImpl(String rpcUrl) {
        this(rpcUrl, null);
    }

    public LiquidityUsdServiceImpl(String rpcUrl, String factory) {
        this.rpcUrl = rpcUrl;
        this.factory = factory;
    }

    @Override
    public synchronized void start() {
        if (running) return;
        running = true;
        worker = new Thread(this::run, "liquidity-usd-valuation");
        worker.setDaemon(true);
        worker.start();
    }

    private void run() {
        try {
            while (running && !Thread.currentThread().isInterrupted()) {
                try {
                    processPending();
                } catch (Exception e) {
                    if (e instanceof InterruptedException) throw (InterruptedException) e;
                    System.err.println("[BSC 共享][USD估值] 暂时失败，稍后重试：" + e.getMessage());
                }
                Thread.sleep(15_000);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            running = false;
        }
    }

    /** Also processes events stored by earlier runs. Uses its own session and transaction. */
    public void processPending() throws Exception {
        Web3j rpc = Web3j.build(new HttpService(rpcUrl));
        try (var db = DatabaseSession.open()) {
            DatabaseSchema.initialize(db);
            var mapper = db.getMapper(LiquidityValuationMapper.class);
            var retries = factory == null ? mapper.dueRetries() : mapper.dueRetriesForFactory(factory);
            long maxId = mapper.maxEventId();
            // Revisit older IDs periodically for late commits or previously unavailable pool metadata.
            if (lastEventId >= maxId && System.nanoTime() - lastRecheck >= Duration.ofHours(1).toNanos()) {
                lastEventId = 0;
                lastRecheck = System.nanoTime();
            }
            int limit = BATCH_SIZE - retries.size();
            long endId = Math.min(maxId, lastEventId + EVENT_WINDOW);
            var fresh = factory == null ? mapper.pending(lastEventId, endId, limit)
                    : mapper.pendingForFactory(lastEventId, endId, limit, factory);
            // Do not hold a long-running read transaction across external price requests.
            db.commit(true);
            var tasks = new java.util.ArrayList<>(retries);
            tasks.addAll(fresh);
            for (var task : tasks) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                LiquidityValuation valuation = value(task, rpc);
                valuation.setFactoryName(task.getDexName());
                try {
                    mapper.upsert(valuation);
                    db.commit();
                } catch (RuntimeException e) {
                    db.rollback();
                    System.err.printf("[%s][USD估值入库失败] pool=%s block=%d tx=%s: %s%n",
                            task.getDexName(), task.getPool(), task.getBlockNumber(), task.getTxHash(), e.getMessage());
                    throw e;
                }
                System.out.printf("[%s][USD估值] %s pool=%s block=%d USD=%s 状态=%s 说明=%s%n",
                        task.getDexName(),
                        "MINT".equals(task.getEventType()) ? "注入流动性" : "撤销流动性",
                        task.getPool(), task.getBlockNumber(),
                        valuation.getTotalUsd() == null ? "待估值" : valuation.getTotalUsd().stripTrailingZeros().toPlainString(),
                        valuation.getStatus(), valuation.getMessage());
                Thread.sleep(1_000);
            }
            // Never advance over an unprocessed task. Failed batches are retried from the same window.
            lastEventId = fresh.size() == limit ? fresh.get(fresh.size() - 1).getEventId() : endId;
        } finally {
            rpc.shutdown();
        }
    }

    private LiquidityValuation value(LiquidityValuationTask task, Web3j rpc) throws InterruptedException {
        Long timestamp = null;
        JsonNode data = null;
        try {
            timestamp = blockTimestamp(task, rpc);
            data = fetchPrices(task, timestamp);
            JsonNode coin0 = data.path("coins").path("bsc:" + task.getToken0().toLowerCase(java.util.Locale.ROOT));
            JsonNode coin1 = data.path("coins").path("bsc:" + task.getToken1().toLowerCase(java.util.Locale.ROOT));
            BigDecimal price0 = usablePrice(coin0, timestamp);
            BigDecimal price1 = usablePrice(coin1, timestamp);
            BigDecimal usd0 = componentUsd(task.getAmount0(), coin0, price0);
            BigDecimal usd1 = componentUsd(task.getAmount1(), coin1, price1);
            boolean complete = usd0 != null && usd1 != null;
            BigDecimal total = complete ? fit(usd0.add(usd1), 4) : null;
            String message = complete ? "按事件时间附近的外部历史价格估算"
                    : "缺少可靠历史价格或代币精度，已知的一侧金额已保存";
            return new LiquidityValuation(null, task.getChainId(), task.getTxHash(), task.getLogIndex(),
                    task.getToken0(), task.getToken1(), timestamp,
                    storedUsd(price0), storedUsd(price1), storedUsd(usd0), storedUsd(usd1),
                    total, complete ? "VALUED" : "PENDING_PRICE",
                    auditData(data), message, complete ? null : LocalDateTime.now().plusMinutes(15), null, null);
        } catch (IOException | RuntimeException e) {
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            if (message.length() > 500) message = message.substring(0, 500);
            return new LiquidityValuation(null, task.getChainId(), task.getTxHash(), task.getLogIndex(),
                    task.getToken0(), task.getToken1(), timestamp,
                    null, null, null, null, null, "RETRY", data == null ? null : auditData(data),
                    message, LocalDateTime.now().plusMinutes(15), null, null);
        }
    }

    private String auditData(JsonNode quotes) {
        var audit = json.createObjectNode();
        audit.put("source", "DEFILLAMA");
        audit.set("response", quotes);
        return audit.toString();
    }

    private long blockTimestamp(LiquidityValuationTask task, Web3j rpc) throws IOException {
        Long timestamp = timestamps.get(task.getBlockHash());
        if (timestamp != null) return timestamp;
        var response = rpc.ethGetBlockByNumber(
                DefaultBlockParameter.valueOf(BigInteger.valueOf(task.getBlockNumber())), false).send();
        var block = response.getBlock();
        if (response.hasError() || block == null || !task.getBlockHash().equalsIgnoreCase(block.getHash())
                || block.getNumber().longValueExact() != task.getBlockNumber()) {
            throw new IOException("无法获取事件区块时间或区块哈希不匹配");
        }
        timestamp = block.getTimestamp().longValueExact();
        timestamps.put(task.getBlockHash(), timestamp);
        return timestamp;
    }

    private JsonNode fetchPrices(LiquidityValuationTask task, long timestamp)
            throws IOException, InterruptedException {
        String path = timestamp + "/bsc:" + task.getToken0().toLowerCase(java.util.Locale.ROOT)
                + ",bsc:" + task.getToken1().toLowerCase(java.util.Locale.ROOT);
        JsonNode cached = prices.get(path);
        if (cached != null) return cached;
        var request = HttpRequest.newBuilder(URI.create("https://coins.llama.fi/prices/historical/" + path))
                .timeout(Duration.ofSeconds(15)).header("User-Agent", "token-intelligence/1.0").GET().build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new IOException("DefiLlama HTTP " + response.statusCode());
        JsonNode data = json.readTree(response.body());
        if (data == null || !data.path("coins").isObject()) throw new IOException("价格接口返回格式异常");
        // Only cache complete reliable responses; missing prices can be retried later.
        if (usablePrice(data.path("coins").path("bsc:" + task.getToken0().toLowerCase(java.util.Locale.ROOT)), timestamp) != null
                && usablePrice(data.path("coins").path("bsc:" + task.getToken1().toLowerCase(java.util.Locale.ROOT)), timestamp) != null) {
            prices.put(path, data);
        }
        return data;
    }

    private static BigDecimal usablePrice(JsonNode coin, long timestamp) {
        if (!coin.path("price").isNumber() || !coin.path("confidence").isNumber()
                || coin.path("confidence").decimalValue().compareTo(MIN_CONFIDENCE) < 0
                || !coin.path("timestamp").isIntegralNumber() || !coin.path("timestamp").canConvertToLong()) return null;
        long quoteTime = coin.path("timestamp").longValue();
        if (quoteTime < 0 || quoteTime < timestamp - MAX_PRICE_AGE_SECONDS
                || quoteTime > timestamp + MAX_PRICE_AGE_SECONDS) return null;
        BigDecimal price = coin.path("price").decimalValue();
        return price.signum() <= 0 ? null : fit(price, 30);
    }

    private static BigDecimal componentUsd(BigInteger raw, JsonNode coin, BigDecimal price) {
        if (raw.signum() == 0) return BigDecimal.ZERO.setScale(18);
        if (raw.signum() < 0 || price == null || !coin.path("decimals").isInt()) return null;
        int decimals = coin.path("decimals").intValue();
        if (decimals < 0 || decimals > 255) return null;
        return fit(new BigDecimal(raw).movePointLeft(decimals).multiply(price), 18);
    }

    private static BigDecimal fit(BigDecimal value, int scale) {
        BigDecimal rounded = value.setScale(scale, RoundingMode.HALF_UP);
        if (rounded.precision() > 65) throw new ArithmeticException("USD金额超出数据库可保存范围");
        return rounded;
    }

    // Calculate using the full quote first, then round only the persisted USD fields.
    private static BigDecimal storedUsd(BigDecimal value) {
        return value == null ? null : fit(value, 4);
    }

    private static <T> Map<String, T> boundedCache() {
        return new LinkedHashMap<>(256, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, T> eldest) {
                return size() > 256;
            }
        };
    }

    @Override
    public synchronized void close() {
        running = false;
        if (worker != null) worker.interrupt();
    }
}
