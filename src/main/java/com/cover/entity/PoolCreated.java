package com.cover.entity;

/** A row in uniswap_v3_pool_created. */
public record PoolCreated(Long id, long chainId, String factory, long blockNumber, String blockHash,
                          String txHash, long logIndex, String token0, String token1,
                          int fee, int tickSpacing, String pool) {}
