package com.cover.entity;

import com.baomidou.mybatisplus.annotation.*;

/** A row in uniswap_v3_pool_created. */
@TableName("uniswap_v3_pool_created")
public record PoolCreated(@TableId(type = IdType.AUTO) Long id, long chainId, String factory, long blockNumber, String blockHash,
                          String txHash, long logIndex, String token0, String token1,
                          int fee, int tickSpacing, String pool) {}
