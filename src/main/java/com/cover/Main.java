package com.cover;

import java.io.IOException;
import java.math.BigInteger;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import org.web3j.crypto.Hash;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameter;
import org.web3j.protocol.core.Response;
import org.web3j.protocol.core.methods.request.EthFilter;
import org.web3j.protocol.core.methods.response.EthLog;
import org.web3j.protocol.core.methods.response.Log;
import org.web3j.protocol.exceptions.ClientConnectionException;
import org.web3j.protocol.http.HttpService;

public final class Main {
    // Inclusive. Changing the height starts a separate scan from that block.
    private static final long START_BLOCK = 136825461L;
    private static final String RPC_URL = "https://bsc.blockrazor.xyz";
    // BlockRazor's public eth_getLogs endpoint accepts at most 25 blocks per request.
    private static final int BLOCKS_PER_QUERY = 25;
    private static final long RPC_INTERVAL_MS = 1_500;
    static final long CHAIN_ID = 56;
    static final String FACTORY = "0xdB1d10011AD0Ff90774D0C6Bb92e5C5c8b4461F7";
    private static final String EVENT_TOPIC =
            Hash.sha3String("PoolCreated(address,address,uint24,int24,address)");

    private Main() {}

    public static void main(String[] args) throws Exception {
        if (START_BLOCK < 0) throw new IllegalArgumentException("START_BLOCK must be non-negative");
        Web3j rpc = Web3j.build(new HttpService(RPC_URL));
        try {
            long chain = readChainId(rpc);
            if (chain != CHAIN_ID) throw new IllegalStateException("Expected BSC (56), got chain " + chain);
            try (Connection db = PoolStore.open()) {
                PoolStore.initialize(db);
                long next = PoolStore.nextBlock(db, START_BLOCK);
                System.out.printf("BSC Uniswap V3: start=%d, next=%d, factory=%s%n", START_BLOCK, next, FACTORY);
                while (!Thread.currentThread().isInterrupted()) {
                    try {
                        Thread.sleep(RPC_INTERVAL_MS);
                        var block = checked(rpc.ethGetBlockByNumber(() -> "finalized", false).send(),
                                "eth_getBlockByNumber(finalized)").getBlock();
                        if (block == null) throw new IOException("RPC did not return a finalized block");
                        long finalized = block.getNumber().longValueExact();
                        while (next <= finalized) {
                            long end = Math.min(next + BLOCKS_PER_QUERY - 1, finalized);
                            Thread.sleep(RPC_INTERVAL_MS);
                            List<PoolCreated> pools = readRange(rpc, next, end);
                            PoolStore.save(db, START_BLOCK, end + 1, pools);
                            System.out.printf("Committed BSC blocks %d..%d, PoolCreated=%d%n", next, end, pools.size());
                            next = end + 1;
                        }
                    } catch (IOException | ClientConnectionException e) {
                        System.err.printf("RPC error at block %d. Retrying in 60s. %s%n", next, e.getMessage());
                        Thread.sleep(60_000);
                    }
                }
            }
        } finally {
            rpc.shutdown();
        }
    }

    private static long readChainId(Web3j rpc) throws InterruptedException {
        while (true) {
            try {
                return checked(rpc.ethChainId().send(), "eth_chainId").getChainId().longValueExact();
            } catch (IOException | ClientConnectionException e) {
                System.err.println("Could not read chain ID. Retrying in 60s. " + e.getMessage());
                Thread.sleep(60_000);
            }
        }
    }

    private static List<PoolCreated> readRange(Web3j rpc, long from, long to) throws IOException {
        EthFilter filter = new EthFilter(DefaultBlockParameter.valueOf(BigInteger.valueOf(from)),
                DefaultBlockParameter.valueOf(BigInteger.valueOf(to)), FACTORY);
        filter.addSingleTopic(EVENT_TOPIC);
        EthLog response = checked(rpc.ethGetLogs(filter).send(), "eth_getLogs " + from + ".." + to);
        if (response.getLogs() == null) throw new IOException("RPC omitted logs for blocks " + from + ".." + to);
        List<PoolCreated> pools = new ArrayList<>();
        for (var entry : response.getLogs()) {
            if (!(entry.get() instanceof Log log) || log.isRemoved() || !FACTORY.equalsIgnoreCase(log.getAddress())
                    || log.getBlockNumber().longValueExact() < from || log.getBlockNumber().longValueExact() > to
                    || log.getTopics().size() != 4 || !EVENT_TOPIC.equalsIgnoreCase(log.getTopics().get(0))
                    || log.getData().length() != 130) {
                throw new IllegalStateException("Unexpected PoolCreated log in blocks " + from + ".." + to);
            }
            pools.add(PoolCreated.decode(log));
        }
        return pools;
    }

    private static <T extends Response<?>> T checked(T response, String method) throws IOException {
        if (response.hasError()) throw new IOException(method + " failed: " + response.getError().getMessage());
        if (response.getResult() == null) throw new IOException(method + " returned null");
        return response;
    }
}
