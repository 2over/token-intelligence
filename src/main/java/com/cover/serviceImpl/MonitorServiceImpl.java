package com.cover.serviceImpl;

import com.cover.entity.FactoryScanProgress;
import com.cover.entity.LiquidityEvent;
import com.cover.entity.LiquidityScanProgress;
import com.cover.entity.PoolCreated;
import com.cover.config.DatabaseSession;


import com.cover.service.MonitorService;

import java.io.IOException;
import java.math.BigInteger;
import org.apache.ibatis.session.SqlSession;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameter;
import org.web3j.protocol.core.Response;
import org.web3j.protocol.core.methods.request.EthFilter;
import org.web3j.protocol.core.methods.response.EthLog;
import org.web3j.protocol.core.methods.response.Log;
import org.web3j.protocol.exceptions.ClientConnectionException;
import org.web3j.protocol.http.HttpService;

public final class MonitorServiceImpl implements MonitorService {
    private final long chainId;
    private final String factory;
    private final String dexName;
    private final long startBlock;
    private final String rpcUrl;
    private final int blocksPerQuery;
    private final long rpcIntervalMs;
    private final PoolStore poolMapper = new PoolStore();
    private final LiquidityStore liquidityMapper = new LiquidityStore();

    public MonitorServiceImpl(long chainId, String factory, long startBlock, String rpcUrl,
                              int blocksPerQuery, long rpcIntervalMs) {
        this(chainId, factory, startBlock, rpcUrl, blocksPerQuery, rpcIntervalMs, factory);
    }

    public MonitorServiceImpl(long chainId, String factory, long startBlock, String rpcUrl,
                              int blocksPerQuery, long rpcIntervalMs, String dexName) {
        if (startBlock < 0 || blocksPerQuery <= 0 || rpcIntervalMs < 0) {
            throw new IllegalArgumentException("Invalid monitor configuration");
        }
        this.chainId = chainId;
        this.factory = factory;
        this.dexName = dexName == null || dexName.isBlank() ? factory : dexName;
        this.startBlock = startBlock;
        this.rpcUrl = rpcUrl;
        this.blocksPerQuery = blocksPerQuery;
        this.rpcIntervalMs = rpcIntervalMs;
    }

    @Override
    public void monitor() throws Exception {
        Web3j rpc = Web3j.build(new HttpService(rpcUrl));
        try {
            long chain = readChainId(rpc);
            if (chain != chainId) throw new IllegalStateException("Expected chain " + chainId + ", got " + chain);
            try (SqlSession db = DatabaseSession.open()) {
                poolMapper.initialize(db);
                liquidityMapper.initialize(db);
                long next = poolMapper.findProgress(db, chainId, factory, startBlock).getNextBlock();
                System.out.printf("[%s][监听启用] BSC: start=%d, next=%d, factory=%s%n", dexName, startBlock, next, factory);
                while (!Thread.currentThread().isInterrupted()) {
                    try {
                        Thread.sleep(rpcIntervalMs);
                        var block = checked(rpc.ethGetBlockByNumber(() -> "finalized", false).send(),
                                "eth_getBlockByNumber(finalized)").getBlock();
                        if (block == null) throw new IOException("RPC did not return a finalized block");
                        long finalized = block.getNumber().longValueExact();
                        while (!Thread.currentThread().isInterrupted()) {
                            boolean scannedFactory = next <= finalized;
                            if (scannedFactory) {
                                long end = Math.min(next + blocksPerQuery - 1, finalized);
                                Thread.sleep(rpcIntervalMs);
                                List<PoolCreated> pools = readRange(rpc, next, end);
                                poolMapper.save(db, new FactoryScanProgress(null, chainId, factory, startBlock, end + 1, null, null), pools);
                                System.out.printf("[%s][入库成功] 区块范围=%d..%d, PoolCreated=%d%n", dexName, next, end, pools.size());
                                next = end + 1;
                            }
                            // Interleave factory discovery with liquidity backfill and live scanning.
                            boolean scannedLiquidity = scanLiquidity(rpc, db, finalized);
                            if (!scannedFactory && !scannedLiquidity) break;
                        }
                    } catch (IOException | ClientConnectionException e) {
                        System.err.printf("[%s][RPC重试] 区块=%d，60秒后重试: %s%n", dexName, next, e.getMessage());
                        Thread.sleep(60_000);
                    }
                }
            }
        } finally {
            rpc.shutdown();
        }
    }

    private boolean scanLiquidity(Web3j rpc, SqlSession db, long finalized)
            throws IOException, SQLException, InterruptedException {
        List<LiquidityScanProgress> pending = liquidityMapper.pending(db, chainId, factory, finalized);
        if (pending.isEmpty()) return false;

        long from = pending.get(0).getNextBlock();
        long to = Math.min(from + blocksPerQuery - 1, finalized);
        List<LiquidityScanProgress> scanned = pending.stream()
                .filter(cursor -> cursor.getNextBlock() >= from && cursor.getNextBlock() <= to).toList();
        Map<String, Long> starts = scanned.stream().collect(Collectors.toMap(
                LiquidityScanProgress::getPool, LiquidityScanProgress::getNextBlock));
        EthFilter filter = new EthFilter(DefaultBlockParameter.valueOf(BigInteger.valueOf(from)),
                DefaultBlockParameter.valueOf(BigInteger.valueOf(to)),
                scanned.stream().map(LiquidityScanProgress::getPool).toList());
        filter.addOptionalTopics(EventDecoder.MINT_TOPIC, EventDecoder.BURN_TOPIC);
        Thread.sleep(rpcIntervalMs);
        EthLog response = checked(rpc.ethGetLogs(filter).send(), "liquidity eth_getLogs " + from + ".." + to);
        if (response.getLogs() == null) throw new IOException("RPC omitted liquidity logs");

        List<LiquidityEvent> events = new ArrayList<>();
        for (var entry : response.getLogs()) {
            if (!(entry.get() instanceof Log log) || log.isRemoved()) {
                throw new IllegalStateException("Unexpected liquidity log in " + from + ".." + to);
            }
            long height = log.getBlockNumber().longValueExact();
            Long poolStart = starts.get(log.getAddress().toLowerCase(Locale.ROOT));
            if (poolStart == null || height < from || height > to) {
                throw new IllegalStateException("Liquidity log outside requested range or pool");
            }
            if (height >= poolStart) events.add(EventDecoder.decodeLiquidity(chainId, log));
        }
        List<LiquidityScanProgress> progress = scanned.stream()
                .map(cursor -> new LiquidityScanProgress(cursor.getId(), cursor.getChainId(), cursor.getPool(), to + 1, null, null)).toList();
        liquidityMapper.save(db, progress, events);
        for (LiquidityEvent event : events) {
            System.out.printf("[%s][FINALIZED] %s pool=%s block=%d liquidity=%s amount0=%s amount1=%s tx=%s%n",
                    dexName, event.getEventType(), event.getPool(), event.getBlockNumber(), event.getLiquidity(),
                    event.getAmount0(), event.getAmount1(), event.getTxHash());
        }
        return true;
    }

    private long readChainId(Web3j rpc) throws InterruptedException {
        while (true) {
            try {
                return checked(rpc.ethChainId().send(), "eth_chainId").getChainId().longValueExact();
            } catch (IOException | ClientConnectionException e) {
                System.err.printf("[%s][RPC重试] 无法读取 chain ID，60秒后重试: %s%n", dexName, e.getMessage());
                Thread.sleep(60_000);
            }
        }
    }

    private List<PoolCreated> readRange(Web3j rpc, long from, long to) throws IOException {
        EthFilter filter = new EthFilter(DefaultBlockParameter.valueOf(BigInteger.valueOf(from)),
                DefaultBlockParameter.valueOf(BigInteger.valueOf(to)), factory);
        filter.addSingleTopic(EventDecoder.POOL_CREATED_TOPIC);
        EthLog response = checked(rpc.ethGetLogs(filter).send(), "eth_getLogs " + from + ".." + to);
        if (response.getLogs() == null) throw new IOException("RPC omitted logs for blocks " + from + ".." + to);
        List<PoolCreated> pools = new ArrayList<>();
        for (var entry : response.getLogs()) {
            if (!(entry.get() instanceof Log log) || log.isRemoved() || !factory.equalsIgnoreCase(log.getAddress())
                    || log.getBlockNumber().longValueExact() < from || log.getBlockNumber().longValueExact() > to
                    || log.getTopics().size() != 4 || !EventDecoder.POOL_CREATED_TOPIC.equalsIgnoreCase(log.getTopics().get(0))
                    || log.getData().length() != 130) {
                throw new IllegalStateException("Unexpected PoolCreated log in blocks " + from + ".." + to);
            }
            pools.add(EventDecoder.decodePoolCreated(chainId, factory, log));
        }
        return pools;
    }

    private static <T extends Response<?>> T checked(T response, String method) throws IOException {
        if (response.hasError()) throw new IOException(method + " failed: " + response.getError().getMessage());
        if (response.getResult() == null) throw new IOException(method + " returned null");
        return response;
    }
}
