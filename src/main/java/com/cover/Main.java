package com.cover;

import com.cover.service.MonitorService;
import com.cover.serviceImpl.MonitorServiceImpl;

public final class Main {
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
        MonitorService monitorService = new MonitorServiceImpl(
                CHAIN_ID, FACTORY, START_BLOCK, RPC_URL, BLOCKS_PER_QUERY, RPC_INTERVAL_MS);
        monitorService.monitor();
    }
}
