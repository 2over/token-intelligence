package com.cover.entity;

import java.math.BigInteger;

/** A row in uniswap_v3_liquidity_events. */
public record LiquidityEvent(Long id, long chainId, long blockNumber, String blockHash, String txHash,
                             long logIndex, String pool, String eventType, String sender,
                             String owner, int tickLower, int tickUpper, BigInteger liquidity,
                             BigInteger amount0, BigInteger amount1) {}
