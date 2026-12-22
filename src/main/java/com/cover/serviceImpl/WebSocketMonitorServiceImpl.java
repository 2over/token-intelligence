package com.cover.serviceImpl;

import com.cover.entity.LiquidityEvent;
import com.cover.entity.LiveScanProgress;
import com.cover.entity.PoolCreated;
import com.cover.config.DatabaseSession;


import com.cover.service.MonitorService;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.Request;
import org.web3j.protocol.core.methods.response.EthLog;
import org.web3j.protocol.core.methods.response.Log;
import org.web3j.protocol.http.HttpService;
import org.web3j.protocol.exceptions.ClientConnectionException;
import org.web3j.utils.Numeric;

import java.io.IOException;
import java.math.BigInteger;
import java.net.http.HttpClient;
import org.apache.ibatis.session.SqlSession;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutionException;

/**
 * Receives live notifications over WebSocket and commits the authoritative finalized
 * logs in bounded ranges, including any blocks missed during a disconnection.
 */
public final class WebSocketMonitorServiceImpl implements MonitorService {
    private static final List<String> TOPICS = List.of(EventDecoder.POOL_CREATED_TOPIC,
            EventDecoder.MINT_TOPIC, EventDecoder.BURN_TOPIC);
    private final long chainId;
    private final String factory;
    private final String wsUrl;
    private final String rpcUrl;
    private final long startBlock;
    private final int blocksPerQuery;
    private final long rpcIntervalMs;
    private final long finalizedPollMs;
    private final int catchupConcurrency;
    private final LiveScanStore mapper = new LiveScanStore();
    private final PoolCatalogStore catalog = new PoolCatalogStore();
    private final HttpClient wsHttp = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();

    public WebSocketMonitorServiceImpl(long chainId, String factory, String wsUrl, String rpcUrl,
                                       long startBlock, int blocksPerQuery, long rpcIntervalMs,
                                       long finalizedPollMs) {
        this(chainId, factory, wsUrl, rpcUrl, startBlock, blocksPerQuery, rpcIntervalMs, finalizedPollMs, 1);
    }

    public WebSocketMonitorServiceImpl(long chainId, String factory, String wsUrl, String rpcUrl,
                                       long startBlock, int blocksPerQuery, long rpcIntervalMs,
                                       long finalizedPollMs, int catchupConcurrency) {
        if (startBlock < 0 || blocksPerQuery <= 0 || rpcIntervalMs < 0 || finalizedPollMs < 1
                || catchupConcurrency < 1 || catchupConcurrency > 16) {
            throw new IllegalArgumentException("Invalid realtime monitor configuration");
        }
        this.chainId = chainId;
        this.factory = factory.toLowerCase(Locale.ROOT);
        this.wsUrl = wsUrl;
        this.rpcUrl = rpcUrl;
        this.startBlock = startBlock;
        this.blocksPerQuery = blocksPerQuery;
        this.rpcIntervalMs = rpcIntervalMs;
        this.finalizedPollMs = finalizedPollMs;
        this.catchupConcurrency = catchupConcurrency;
    }

    @Override
    public void monitor() throws Exception {
        HttpService service = new HttpService(rpcUrl);
        Web3j rpc = Web3j.build(service);
        ExecutorService fetchers = Executors.newFixedThreadPool(catchupConcurrency);
        try (SqlSession db = DatabaseSession.open()) {
            var id = rpc.ethChainId().send();
            if (id.hasError() || id.getResult() == null || id.getChainId().longValueExact() != chainId) {
                throw new IOException("HTTP RPC must be on chain " + chainId);
            }
            mapper.initialize(db);
            LiveScanProgress progress = mapper.getOrCreate(db, chainId, factory, startBlock);
            Map<String, Long> known = new ConcurrentHashMap<>(catalog.loadPoolHeights(db, chainId, factory));
            if (known.isEmpty()) throw new IllegalStateException("Pool catalog empty; import history first");
            System.out.printf("Realtime BSC: pools=%d, start=%d, next=%d%n",
                    known.size(), progress.getStartBlock(), progress.getNextBlock());

            while (!Thread.currentThread().isInterrupted()) {
                Map<String, Long> candidates = new ConcurrentHashMap<>();
                try (var ws = BscWebSocketClient.connect(wsHttp, wsUrl, chainId, TOPICS,
                        log -> preview(log, known, candidates))) {
                    System.out.println("WebSocket connected: subscribed to PoolCreated / Mint / Burn and newHeads");
                    while (!Thread.currentThread().isInterrupted()) {
                        ws.checkConnection();
                        long finalized = finalizedHeight(rpc);
                        System.out.printf("[LIVE STATUS 监听进度] 最新接收高度=%s, 本轮最终确认目标=%d,"
                                        + " 已处理入库高度=%d, 本轮待补扫区块数=%d%n",
                                ws.latestHead() < 0 ? "等待新区块通知" : Long.toString(ws.latestHead()),
                                finalized, progress.getNextBlock() - 1,
                                Math.max(0, finalized - progress.getNextBlock() + 1));
                        long catchupStarted = System.nanoTime();
                        long catchupFrom = progress.getNextBlock();
                        int windows = 0;
                        while (progress.getNextBlock() <= finalized && !Thread.currentThread().isInterrupted()) {
                            ws.checkConnection();
                            long from = progress.getNextBlock();
                            long to = Math.min(from + (long) blocksPerQuery * catchupConcurrency - 1, finalized);
                            Batch batch = readBatch(service, from, to, known, fetchers);
                            progress = mapper.save(db, progress, to + 1, batch.pools(), batch.events());
                            for (PoolCreated pool : batch.pools()) {
                                known.put(pool.getPool().toLowerCase(Locale.ROOT), pool.getBlockNumber());
                                candidates.remove(pool.getPool().toLowerCase(Locale.ROOT));
                                System.out.printf("[FINALIZED] PoolCreated pool=%s block=%d tx=%s%n",
                                        pool.getPool(), pool.getBlockNumber(), pool.getTxHash());
                            }
                            for (LiquidityEvent event : batch.events()) print("FINALIZED", event);
                            if (++windows % 20 == 0) finalized = finalizedHeight(rpc);
                            double seconds = (System.nanoTime() - catchupStarted) / 1_000_000_000.0;
                            double speed = (progress.getNextBlock() - catchupFrom) / Math.max(seconds, 0.001);
                            System.out.printf("[入库成功] 区块范围=%d..%d, 新建池事件数=%d, 添加/撤销流动性事件数=%d,"
                                            + " 监控池数量=%d, 本轮最终确认目标=%d, 本轮待补扫区块数=%d,"
                                            + " 平均处理速度=%.1f区块/秒%n",
                                    from, to, batch.pools().size(), batch.events().size(), known.size(),
                                    finalized, Math.max(0, finalized - to), speed);
                        }
                        Thread.sleep(finalizedPollMs);
                    }
                } catch (IOException | ClientConnectionException e) {
                    System.err.printf("Live connection or RPC error; resume from block %d in 10s. %s%n",
                            progress.getNextBlock(), e.getMessage());
                    Thread.sleep(10_000);
                }
            }
        } finally {
            fetchers.shutdownNow();
            rpc.shutdown();
        }
    }

    private long finalizedHeight(Web3j rpc) throws IOException {
        var result = rpc.ethGetBlockByNumber(() -> "finalized", false).send();
        if (result.hasError() || result.getBlock() == null) {
            throw new IOException("Could not read finalized BSC height");
        }
        return result.getBlock().getNumber().longValueExact();
    }

    private Batch readBatch(HttpService service, long from, long to, Map<String, Long> known,
                            ExecutorService fetchers) throws IOException, InterruptedException {
        List<Future<List<Log>>> requests = new ArrayList<>();
        List<Log> logs = new ArrayList<>();
        try {
            for (long first = from; first <= to; first += blocksPerQuery) {
                long rangeFrom = first;
                long rangeTo = Math.min(first + blocksPerQuery - 1L, to);
                Thread.sleep(rpcIntervalMs);
                requests.add(fetchers.submit(() -> readLogs(service, rangeFrom, rangeTo)));
            }
            for (var request : requests) {
                try {
                    logs.addAll(request.get());
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof IOException error) throw error;
                    if (cause instanceof ClientConnectionException error) throw error;
                    throw new IOException("Parallel catch-up failed", cause);
                }
            }
        } finally {
            // No event or checkpoint is committed until every range in this window succeeds.
            requests.forEach(request -> request.cancel(true));
        }
        return decodeBatch(logs, known);
    }

    private List<Log> readLogs(HttpService service, long from, long to) throws IOException {
        // An OR filter on topic0 keeps the number of catch-up requests independent of pool count.
        Map<String, Object> filter = Map.of("fromBlock", Numeric.encodeQuantity(BigInteger.valueOf(from)),
                "toBlock", Numeric.encodeQuantity(BigInteger.valueOf(to)), "topics", List.of(TOPICS));
        EthLog response = new Request<>("eth_getLogs", List.of(filter), service, EthLog.class).send();
        if (response.hasError() || response.getLogs() == null) {
            throw new IOException("eth_getLogs " + from + ".." + to + " failed: "
                    + (response.hasError() ? response.getError().getMessage() : "missing result"));
        }
        List<Log> logs = new ArrayList<>();
        for (var item : response.getLogs()) {
            if (!(item.get() instanceof Log log) || log.isRemoved()
                    || log.getBlockNumber().longValueExact() < from || log.getBlockNumber().longValueExact() > to
                    || log.getTopics() == null || log.getTopics().isEmpty()) {
                throw new IOException("Invalid finalized log response in " + from + ".." + to);
            }
            logs.add(log);
        }
        return logs;
    }

    private Batch decodeBatch(List<Log> logs, Map<String, Long> known) throws IOException {
        logs.sort(Comparator.comparing(Log::getBlockNumber).thenComparing(Log::getLogIndex));
        List<PoolCreated> pools = new ArrayList<>();
        List<LiquidityEvent> events = new ArrayList<>();
        Map<String, Long> createdHere = new java.util.HashMap<>();
        for (Log log : logs) {
            String signature = log.getTopics().get(0);
            String address = log.getAddress().toLowerCase(Locale.ROOT);
            if (EventDecoder.POOL_CREATED_TOPIC.equalsIgnoreCase(signature) && factory.equals(address)) {
                validatePoolCreated(log);
                PoolCreated pool = EventDecoder.decodePoolCreated(chainId, factory, log);
                pools.add(pool);
                createdHere.put(pool.getPool().toLowerCase(Locale.ROOT), pool.getBlockNumber());
            } else if (isLiquidity(signature)) {
                Long created = createdHere.get(address);
                if (created == null) created = known.get(address);
                if (created != null && created <= log.getBlockNumber().longValueExact()) {
                    events.add(EventDecoder.decodeLiquidity(chainId, log));
                }
            }
        }
        return new Batch(pools, events);
    }

    private void preview(Log log, Map<String, Long> known, Map<String, Long> candidates) {
        if (log.getTopics() == null || log.getTopics().isEmpty() || log.getAddress() == null) return;
        String signature = log.getTopics().get(0);
        String address = log.getAddress().toLowerCase(Locale.ROOT);
        String label = log.isRemoved() ? "WS REMOVED" : "WS PENDING";
        try {
            if (EventDecoder.POOL_CREATED_TOPIC.equalsIgnoreCase(signature) && factory.equals(address)) {
                validatePoolCreated(log);
                PoolCreated pool = EventDecoder.decodePoolCreated(chainId, factory, log);
                String key = pool.getPool().toLowerCase(Locale.ROOT);
                if (log.isRemoved()) candidates.remove(key);
                else candidates.put(key, pool.getBlockNumber());
                System.out.printf("[%s] PoolCreated pool=%s block=%d tx=%s%n",
                        label, pool.getPool(), pool.getBlockNumber(), pool.getTxHash());
            } else if (isLiquidity(signature) && (known.containsKey(address) || candidates.containsKey(address))) {
                print(label, EventDecoder.decodeLiquidity(chainId, log));
            }
        } catch (RuntimeException | IOException e) {
            System.err.println("Invalid WebSocket preview; authoritative backfill will retry the block: " + e.getMessage());
        }
    }

    private static boolean isLiquidity(String topic) {
        return EventDecoder.MINT_TOPIC.equalsIgnoreCase(topic) || EventDecoder.BURN_TOPIC.equalsIgnoreCase(topic);
    }

    private static void validatePoolCreated(Log log) throws IOException {
        if (log.getTopics().size() != 4 || log.getData() == null || log.getData().length() != 130) {
            throw new IOException("Invalid PoolCreated log " + log.getTransactionHash());
        }
    }

    private static void print(String label, LiquidityEvent event) {
        System.out.printf("[%s] %s pool=%s block=%d liquidity=%s amount0=%s amount1=%s tx=%s%n",
                label, event.getEventType(), event.getPool(), event.getBlockNumber(), event.getLiquidity(),
                event.getAmount0(), event.getAmount1(), event.getTxHash());
    }

    private record Batch(List<PoolCreated> pools, List<LiquidityEvent> events) {}
}
