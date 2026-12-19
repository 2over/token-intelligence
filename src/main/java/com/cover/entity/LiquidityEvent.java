package com.cover.entity;

import com.baomidou.mybatisplus.annotation.*;

import java.math.BigInteger;

/** A row in uniswap_v3_liquidity_events. */
@TableName("uniswap_v3_liquidity_events")
public record LiquidityEvent(@TableId(type = IdType.AUTO) Long id, long chainId, long blockNumber, String blockHash, String txHash,
                             long logIndex, String pool, String eventType, String sender,
                             String owner, int tickLower, int tickUpper, BigInteger liquidity,
                             BigInteger amount0, BigInteger amount1) {}
