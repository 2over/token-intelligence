package com.cover;

import com.cover.service.MonitorService;
import com.cover.serviceImpl.MonitorServiceImpl;
import com.cover.service.PoolHistoryService;
import com.cover.serviceImpl.GraphPoolHistoryServiceImpl;
import com.cover.serviceImpl.SqdPoolHistoryServiceImpl;

public final class Main {
    // Default mode: backfill all discovered pools up to the finalized height at startup.
    private static final boolean HISTORY_REPLAY = true;
    private static final String HISTORY_SOURCE = "GRAPH"; // GRAPH or SQD
    private static final String GRAPH_SUBGRAPH_ID = "7XgdLW3bts4HktCYsu9dy8bEnuiNeZuftcuK3Aj4JXYV";
    private static final int GRAPH_PAGE_SIZE = 1_000;
    // BSC deployment transaction of the official Uniswap V3 Factory.
    private static final long HISTORY_START_BLOCK = 26_324_014L;
    private static final String SQD_PORTAL_URL = "https://portal.sqd.dev/datasets/binance-mainnet";
    private static final int SQD_BLOCKS_PER_QUERY = 1_000_000;
    // Inclusive. Changing the height starts a separate scan from that block.
    private static final long START_BLOCK = 136825461L;
    private static final String RPC_URL = "https://bsc.blockrazor.xyz";
    // BlockRazor's public eth_getLogs endpoint accepts at most 25 blocks per request.
    private static final int BLOCKS_PER_QUERY = 25;
    private static final long RPC_INTERVAL_MS = 1_500;
    private static final long CHAIN_ID = 56;
    private static final String FACTORY = "0xdB1d10011AD0Ff90774D0C6Bb92e5C5c8b4461F7";

    private Main() {}

    public static void main(String[] args) throws Exception {
        if (HISTORY_REPLAY) {
            PoolHistoryService historyService = switch (HISTORY_SOURCE) {
                case "GRAPH" -> new GraphPoolHistoryServiceImpl(
                        CHAIN_ID, FACTORY, GRAPH_SUBGRAPH_ID, RPC_URL, GRAPH_PAGE_SIZE);
                case "SQD" -> new SqdPoolHistoryServiceImpl(
                        CHAIN_ID, FACTORY, HISTORY_START_BLOCK, SQD_PORTAL_URL, SQD_BLOCKS_PER_QUERY);
                default -> throw new IllegalArgumentException("Unknown HISTORY_SOURCE: " + HISTORY_SOURCE);
            };
            historyService.replay();
            return;
        }
        MonitorService monitorService = new MonitorServiceImpl(
                CHAIN_ID, FACTORY, START_BLOCK, RPC_URL, BLOCKS_PER_QUERY, RPC_INTERVAL_MS);
        monitorService.monitor();
    }
}
