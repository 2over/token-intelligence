package com.cover.entity;

import java.math.BigInteger;

/** Confirmed liquidity event joined to its pool's two token addresses. */
public record LiquidityValuationTask(long chainId, long blockNumber, String blockHash,
                                     String txHash, long logIndex, String pool, String eventType,
                                     BigInteger amount0, BigInteger amount1, String token0, String token1) {}
