package com.cover.serviceImpl;

import com.cover.entity.LiquidityEvent;
import com.cover.entity.PoolCreated;

import java.math.BigInteger;
import java.util.HexFormat;
import java.util.List;

import org.web3j.crypto.Hash;
import org.web3j.protocol.core.methods.response.Log;

/** Converts Web3j event logs into database entities. */
final class EventDecoder {
    static final String POOL_CREATED_TOPIC =
            Hash.sha3String("PoolCreated(address,address,uint24,int24,address)");
    static final String MINT_TOPIC =
            Hash.sha3String("Mint(address,address,int24,int24,uint128,uint256,uint256)");
    static final String BURN_TOPIC =
            Hash.sha3String("Burn(address,int24,int24,uint128,uint256,uint256)");

    private EventDecoder() {}

    static PoolCreated decodePoolCreated(long chainId, String factory, Log log) {
        return decodePoolCreated(chainId, factory, log.getBlockNumber().longValueExact(), log.getBlockHash(),
                log.getTransactionHash(), log.getLogIndex().longValueExact(), log.getTopics(), log.getData());
    }

    static PoolCreated decodePoolCreated(long chainId, String factory, long blockNumber, String blockHash,
                                         String txHash, long logIndex, List<String> topics, String rawData) {
        String data = rawData.substring(2);
        int fee = new BigInteger(topics.get(3).substring(2), 16).intValueExact();
        return new PoolCreated(null, chainId, factory, blockNumber, blockHash, txHash, logIndex,
                address(topics.get(1)), address(topics.get(2)), fee, signedWord(word(data, 0)),
                address(word(data, 1)), null, null);
    }

    static LiquidityEvent decodeLiquidity(long chainId, Log log) {
        var topics = log.getTopics();
        boolean mint = MINT_TOPIC.equalsIgnoreCase(topics.get(0));
        if ((!mint && !BURN_TOPIC.equalsIgnoreCase(topics.get(0))) || topics.size() != 4
                || log.getData().length() != (mint ? 258 : 194)) {
            throw new IllegalArgumentException("Invalid Mint/Burn log: " + log.getTransactionHash());
        }
        String data = log.getData().substring(2);
        int offset = mint ? 1 : 0;
        return new LiquidityEvent(null, chainId, log.getBlockNumber().longValueExact(), log.getBlockHash(),
                log.getTransactionHash(), log.getLogIndex().longValueExact(),
                log.getAddress(), mint ? "MINT" : "BURN", mint ? address(word(data, 0)) : null,
                address(topics.get(1)), signedWord(topics.get(2).substring(2)),
                signedWord(topics.get(3).substring(2)), unsigned(data, offset),
                unsigned(data, offset + 1), unsigned(data, offset + 2), null, null);
    }

    private static String word(String data, int index) {
        return data.substring(index * 64, (index + 1) * 64);
    }

    private static BigInteger unsigned(String data, int index) {
        return new BigInteger(word(data, index), 16);
    }

    // Solidity ABI sign-extends int24 to a full 32-byte word.
    private static int signedWord(String word) {
        return new BigInteger(HexFormat.of().parseHex(word)).intValueExact();
    }

    private static String address(String word) {
        return "0x" + word.substring(word.length() - 40);
    }
}
