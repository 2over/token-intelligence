package com.cover;

import com.cover.service.MonitorService;
import com.cover.service.PoolHistoryService;
import com.cover.serviceImpl.GraphPoolHistoryServiceImpl;
import com.cover.serviceImpl.SqdPoolHistoryServiceImpl;
import com.cover.serviceImpl.WebSocketMonitorServiceImpl;
import com.cover.service.LiquidityValuationService;
import com.cover.serviceImpl.LiquidityUsdServiceImpl;
import com.cover.serviceImpl.ConfiguredPoolHistoryServiceImpl;
import java.util.Locale;

public final class Main {
    // Set true to refresh the historical pool catalog.
    private static final boolean HISTORY_REPLAY = false;
    private static final String HISTORY_SOURCE = "GRAPH"; // GRAPH or SQD
    private static final String GRAPH_SUBGRAPH_ID = "7XgdLW3bts4HktCYsu9dy8bEnuiNeZuftcuK3Aj4JXYV";
    private static final int GRAPH_PAGE_SIZE = 1_000;
    // BSC deployment transaction of the official Uniswap V3 Factory.
    private static final long HISTORY_START_BLOCK = 26_324_014L;
    private static final String SQD_PORTAL_URL = "https://portal.sqd.dev/datasets/binance-mainnet";
    private static final int SQD_BLOCKS_PER_QUERY = 1_000_000;
    private static final String RPC_URL = "https://bsc.blockrazor.xyz";
    // BlockRazor's public eth_getLogs endpoint accepts at most 25 blocks per request.
    private static final int BLOCKS_PER_QUERY = 25;
    // 补扫最多同时请求 4 段；每段仍遵守节点的 25 区块上限。
    private static final int CATCHUP_CONCURRENCY = 4;
    private static final long CATCHUP_REQUEST_INTERVAL_MS = 250;
    private static final String WS_RPC_URL = "wss://bsc-rpc.publicnode.com";
    private static final long FINALIZED_POLL_MS = 5_000;
    private static final long CHAIN_ID = 56;
    private static final String FACTORY = "0xdB1d10011AD0Ff90774D0C6Bb92e5C5c8b4461F7";
    private static final String FACTORY_NAME = "Uniswap V3"; // legacy single-Factory modes

    private Main() {}

    public static void main(String[] args) throws Exception {
        String factory = null;
        if (args.length != 0) {
            if (args.length != 2 || !args[1].matches("(?i)0x[0-9a-f]{40}")
                    || !("--history-only".equals(args[0]) || "--factory".equals(args[0]))) {
                throw new IllegalArgumentException("用法: --factory <Factory 地址> 或 --history-only <Factory 地址>，无参数监听所有已启用的 Factory");
            }
            factory = args[1].toLowerCase(Locale.ROOT);
            if ("--history-only".equals(args[0])) {
                new ConfiguredPoolHistoryServiceImpl(CHAIN_ID, factory, RPC_URL).replay();
                return;
            }
            WebSocketMonitorServiceImpl.checkFactory(CHAIN_ID, factory);
        }
        if (factory == null && HISTORY_REPLAY) {
            PoolHistoryService historyService = switch (HISTORY_SOURCE) {
                case "GRAPH" -> new GraphPoolHistoryServiceImpl(
                        CHAIN_ID, FACTORY, GRAPH_SUBGRAPH_ID, RPC_URL, GRAPH_PAGE_SIZE,
                        GraphPoolHistoryServiceImpl.Schema.UNISWAP, FACTORY_NAME);
                case "SQD" -> new SqdPoolHistoryServiceImpl(
                        CHAIN_ID, FACTORY, HISTORY_START_BLOCK, SQD_PORTAL_URL, SQD_BLOCKS_PER_QUERY, FACTORY_NAME);
                default -> throw new IllegalArgumentException("Unknown HISTORY_SOURCE: " + HISTORY_SOURCE);
            };
            historyService.replay();
            return;
        }
        MonitorService monitorService = new WebSocketMonitorServiceImpl(CHAIN_ID, WS_RPC_URL, RPC_URL,
                        BLOCKS_PER_QUERY, CATCHUP_REQUEST_INTERVAL_MS,
                        FINALIZED_POLL_MS, CATCHUP_CONCURRENCY, factory);
        try (LiquidityValuationService valuation = new LiquidityUsdServiceImpl(RPC_URL, factory)) {
            valuation.start();
            monitorService.monitor();
        }
    }
}
