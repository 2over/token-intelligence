package com.cover;

import java.math.BigInteger;
import java.util.HexFormat;
import org.web3j.protocol.core.methods.response.Log;

record PoolCreated(long blockNumber, String blockHash, String txHash, long logIndex,
                   String token0, String token1, int fee, int tickSpacing, String pool) {
    static PoolCreated decode(Log log) {
        var topics = log.getTopics();
        String data = log.getData().substring(2);
        int fee = new BigInteger(topics.get(3).substring(2), 16).intValueExact();
        // Solidity ABI sign-extends int24 to a full 32-byte word.
        int spacing = new BigInteger(HexFormat.of().parseHex(data.substring(0, 64))).intValueExact();
        return new PoolCreated(log.getBlockNumber().longValueExact(), log.getBlockHash(),
                log.getTransactionHash(), log.getLogIndex().longValueExact(),
                address(topics.get(1)), address(topics.get(2)), fee, spacing, address(data.substring(64)));
    }

    private static String address(String word) {
        return "0x" + word.substring(word.length() - 40);
    }
}
