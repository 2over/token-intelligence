package com.cover.serviceImpl;

import com.cover.config.DatabaseSession;
import com.cover.entity.FactoryMonitorConfig;
import com.cover.mapper.FactoryMonitorConfigMapper;
import com.cover.service.PoolHistoryService;

import java.util.Locale;

/** Runs a single configured Factory's pool history without starting live monitoring. */
public final class ConfiguredPoolHistoryServiceImpl implements PoolHistoryService {
    private final long chainId;
    private final String factory;
    private final String rpcUrl;

    public ConfiguredPoolHistoryServiceImpl(long chainId, String factory, String rpcUrl) {
        if (!factory.matches("(?i)0x[0-9a-f]{40}")) throw new IllegalArgumentException("Invalid Factory address");
        this.chainId = chainId;
        this.factory = factory.toLowerCase(Locale.ROOT);
        this.rpcUrl = rpcUrl;
    }

    @Override
    public void replay() throws Exception {
        FactoryMonitorConfig config;
        try (var db = DatabaseSession.open()) {
            DatabaseSchema.initialize(db);
            config = db.getMapper(FactoryMonitorConfigMapper.class).find(chainId, factory);
        }
        if (config == null) throw new IllegalArgumentException("Factory not configured: " + factory);
        replay(config, rpcUrl);
    }

    /** Returns the SQD resume height, or null after the Graph snapshot has been recorded. */
    static Long replay(FactoryMonitorConfig config, String rpcUrl) throws Exception {
        String factory = config.getFactory().toLowerCase(Locale.ROOT);
        String source = config.getHistorySource().toUpperCase(Locale.ROOT);
        String dexName = config.getDexName() == null || config.getDexName().isBlank() ? factory : config.getDexName();
        System.out.printf("[%s][历史池导入] factory=%s source=%s%n", dexName, factory, source);
        switch (source) {
            case "SQD":
                Long start = config.getHistoryStartBlock();
                if (start == null || start < 0) throw new IllegalArgumentException("Invalid history_start_block");
                return new SqdPoolHistoryServiceImpl(config.getChainId(), factory, start,
                        "https://portal.sqd.dev/datasets/binance-mainnet", 1_000_000, dexName).replayAndGetNextBlock();
            case "GRAPH", "MESSARI":
                String subgraph = config.getGraphSubgraphId();
                if (subgraph == null) throw new IllegalArgumentException("Missing graph_subgraph_id");
                var schema = "MESSARI".equals(source) ? GraphPoolHistoryServiceImpl.Schema.MESSARI
                        : GraphPoolHistoryServiceImpl.Schema.UNISWAP;
                int pageSize = schema == GraphPoolHistoryServiceImpl.Schema.MESSARI ? 250 : 1000;
                new GraphPoolHistoryServiceImpl(config.getChainId(), factory, subgraph, rpcUrl, pageSize, schema, dexName).replay();
                return null;
            default: throw new IllegalArgumentException("Unknown history_source: " + source);
        }
    }
}
