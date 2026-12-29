package com.cover.serviceImpl;

import com.cover.entity.LiquidityEvent;
import com.cover.entity.PoolCreated;
import com.cover.config.DatabaseSession;
import com.cover.mapper.FactoryMonitorConfigMapper;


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
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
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
    private final int blocksPerQuery;
    private final long rpcIntervalMs;
    private final long finalizedPollMs;
    private final int catchupConcurrency;
    private final LiveScanStore mapper = new LiveScanStore();
    private final HttpClient wsHttp = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();

    public WebSocketMonitorServiceImpl(long chainId, String wsUrl, String rpcUrl,
                                       int blocksPerQuery, long rpcIntervalMs,
                                       long finalizedPollMs, int catchupConcurrency) {
        this(chainId, wsUrl, rpcUrl, blocksPerQuery, rpcIntervalMs, finalizedPollMs, catchupConcurrency, null);
    }

    public WebSocketMonitorServiceImpl(long chainId, String wsUrl, String rpcUrl,
                                       int blocksPerQuery, long rpcIntervalMs,
                                       long finalizedPollMs, int catchupConcurrency, String factory) {
        if (blocksPerQuery <= 0 || rpcIntervalMs < 0 || finalizedPollMs < 1
                || catchupConcurrency < 1 || catchupConcurrency > 16) {
            throw new IllegalArgumentException("Invalid realtime monitor configuration");
        }
        this.chainId = chainId;
        this.factory = factory;
        this.wsUrl = wsUrl;
        this.rpcUrl = rpcUrl;
        this.blocksPerQuery = blocksPerQuery;
        this.rpcIntervalMs = rpcIntervalMs;
        this.finalizedPollMs = finalizedPollMs;
        this.catchupConcurrency = catchupConcurrency;
    }

    public static void checkFactory(long chainId, String factory) throws Exception {
        try (var db = DatabaseSession.open()) {
            var mapper = db.getMapper(FactoryMonitorConfigMapper.class);
            if (mapper.historyLockOwner(FactoryHistoryLock.name(chainId, factory)) != null) {
                throw new IllegalStateException("此数据库已有该 Factory 的历史导入任务，请使用独立数据库: " + factory);
            }
            DatabaseSchema.initialize(db);
            var config = mapper.find(chainId, factory);
            if (config == null || !config.isEnabled()) {
                throw new IllegalArgumentException("Factory 未配置或未启用: " + factory);
            }
            System.out.printf("[%s][单 Factory 监听] factory=%s%n", config.getDexName(), factory);
        }
    }

    @Override
    public void monitor() throws Exception {
        HttpService service = new HttpService(rpcUrl);
        Web3j rpc = Web3j.build(service);
        ExecutorService fetchers = Executors.newFixedThreadPool(catchupConcurrency);
        try (SqlSession db = DatabaseSession.open();
             var registry = new FactoryMonitorRegistry(chainId, rpcUrl, factory)) {
            var id = rpc.ethChainId().send();
            if (id.hasError() || id.getResult() == null || id.getChainId().longValueExact() != chainId) {
                throw new IOException("HTTP RPC must be on chain " + chainId);
            }
            mapper.initialize(db);
            String lastFactory = "";
            while (!Thread.currentThread().isInterrupted()) {
                Map<String, String> candidates = new ConcurrentHashMap<>();
                try (var ws = BscWebSocketClient.connect(wsHttp, wsUrl, chainId, TOPICS,
                        log -> preview(log, registry, candidates))) {
                    System.out.println("[BSC 共享][WebSocket] 连接成功，订阅 PoolCreated / Mint / Burn / newHeads");
                    long finalized = -1;
                    long lastRefresh = 0;
                    while (!Thread.currentThread().isInterrupted()) {
                        ws.checkConnection();
                        long now = System.nanoTime();
                        if (finalized < 0 || now - lastRefresh >= finalizedPollMs * 1_000_000L) {
                            finalized = finalizedHeight(rpc);
                            registry.refresh(db, finalized);
                            candidates.entrySet().removeIf(e -> registry.get(e.getValue()) == null);
                            lastRefresh = now;
                            for (var state : registry.states()) {
                                System.out.printf("[%s][LIVE STATUS 监听进度] 最新接收高度=%s, 最终确认目标=%d,"
                                                + " 已处理入库高度=%d, 待补扫区块数=%d%n", state.name,
                                        ws.latestHead() < 0 ? "等待新区块通知" : Long.toString(ws.latestHead()),
                                        finalized, state.progress.getNextBlock() - 1,
                                        Math.max(0, finalized - state.progress.getNextBlock() + 1));
                            }
                        }
                        long target = finalized;
                        List<FactoryMonitorRegistry.State> pending = registry.states().stream()
                                .filter(state -> state.progress.getNextBlock() <= target)
                                .sorted(Comparator.comparing(state -> state.factory)).toList();
                        if (pending.isEmpty()) {
                            Thread.sleep(finalizedPollMs);
                            continue;
                        }
                        // Round-robin between distant cursors; factories within this window share its RPC requests.
                        var selected = pending.get(0);
                        for (var state : pending) {
                            if (state.factory.compareTo(lastFactory) > 0) {
                                selected = state;
                                break;
                            }
                        }
                        lastFactory = selected.factory;
                        long selectedFrom = selected.progress.getNextBlock();
                        long windowSize = (long) blocksPerQuery * catchupConcurrency;
                        // Align nearby cursors in a single window so they converge instead of repeatedly
                        // querying almost identical ranges with a small offset.
                        long from = pending.stream().mapToLong(state -> state.progress.getNextBlock())
                                .filter(next -> next <= selectedFrom && selectedFrom - next < windowSize)
                                .min().orElse(selectedFrom);
                        long to = Math.min(from + windowSize - 1, finalized);
                        long started = System.nanoTime();
                        List<Log> logs = readBatch(service, from, to, fetchers);
                        for (var state : pending) {
                            long next = state.progress.getNextBlock();
                            // Never advance a cursor across a gap to the shared query window.
                            if (next < from || next > to) continue;
                            Batch batch = decodeBatch(logs, state.factory, state.known, next);
                            state.progress = mapper.save(db, state.progress, to + 1, batch.pools(), batch.events());
                            for (PoolCreated pool : batch.pools()) {
                                String key = pool.getPool().toLowerCase(Locale.ROOT);
                                state.known.put(key, pool.getBlockNumber());
                                candidates.remove(key, state.factory);
                                System.out.printf("[%s][FINALIZED] PoolCreated pool=%s block=%d tx=%s%n",
                                        state.name, pool.getPool(), pool.getBlockNumber(), pool.getTxHash());
                            }
                            for (LiquidityEvent event : batch.events()) print(state.name, "FINALIZED", event);
                            double seconds = (System.nanoTime() - started) / 1_000_000_000.0;
                            System.out.printf("[%s][入库成功] 区块范围=%d..%d, 新建池事件数=%d, 添加/撤销流动性事件数=%d,"
                                            + " 监控池数量=%d, 本轮最终确认目标=%d, 待补扫区块数=%d, 本批速度=%.1f区块/秒%n",
                                    state.name, next, to, batch.pools().size(), batch.events().size(),
                                    state.known.size(), finalized, Math.max(0, finalized - to),
                                    (to - next + 1) / Math.max(seconds, 0.001));
                        }
                    }
                } catch (IOException | ClientConnectionException e) {
                    System.err.printf("[BSC 共享][RPC重试] 连接或请求异常，10秒后从已保存的断点继续: %s%n", e.getMessage());
                    db.rollback(true);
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

    private List<Log> readBatch(HttpService service, long from, long to,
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
        logs.sort(Comparator.comparing(Log::getBlockNumber).thenComparing(Log::getLogIndex));
        return logs;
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

    Batch decodeBatch(List<Log> logs, String factory, Map<String, Long> known, long next) throws IOException {
        List<PoolCreated> pools = new ArrayList<>();
        List<LiquidityEvent> events = new ArrayList<>();
        Map<String, Long> createdHere = new java.util.HashMap<>();
        for (Log log : logs) {
            if (log.getBlockNumber().longValueExact() < next) continue;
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

    private void preview(Log log, FactoryMonitorRegistry registry, Map<String, String> candidates) {
        if (log.getTopics() == null || log.getTopics().isEmpty() || log.getAddress() == null) return;
        String signature = log.getTopics().get(0);
        String address = log.getAddress().toLowerCase(Locale.ROOT);
        String label = log.isRemoved() ? "WS REMOVED" : "WS PENDING";
        try {
            var factory = registry.get(address);
            if (EventDecoder.POOL_CREATED_TOPIC.equalsIgnoreCase(signature) && factory != null) {
                validatePoolCreated(log);
                PoolCreated pool = EventDecoder.decodePoolCreated(chainId, address, log);
                String key = pool.getPool().toLowerCase(Locale.ROOT);
                if (log.isRemoved()) candidates.remove(key, address);
                else if (!factory.known.containsKey(key)) candidates.put(key, address);
                System.out.printf("[%s][%s] PoolCreated pool=%s block=%d tx=%s%n",
                        factory.name, label, pool.getPool(), pool.getBlockNumber(), pool.getTxHash());
            } else if (isLiquidity(signature)) {
                for (var state : registry.states()) {
                    if (state.known.containsKey(address) || Objects.equals(candidates.get(address), state.factory)) {
                        print(state.name, label, EventDecoder.decodeLiquidity(chainId, log));
                        break;
                    }
                }
            }
        } catch (RuntimeException | IOException e) {
            System.err.println("[BSC 共享][WS预览异常] 最终确认补扫时会重新处理该区块: " + e.getMessage());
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

    private static void print(String name, String label, LiquidityEvent event) {
        System.out.printf("[%s][%s] %s pool=%s block=%d liquidity=%s amount0=%s amount1=%s tx=%s%n",
                name, label, event.getEventType(), event.getPool(), event.getBlockNumber(), event.getLiquidity(),
                event.getAmount0(), event.getAmount1(), event.getTxHash());
    }

    record Batch(List<PoolCreated> pools, List<LiquidityEvent> events) {}
}
