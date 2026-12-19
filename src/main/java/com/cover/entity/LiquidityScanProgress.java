package com.cover.entity;

import com.baomidou.mybatisplus.annotation.*;

/** A row in uniswap_v3_liquidity_scan_progress, or a pending pool's initial cursor. */
@TableName("uniswap_v3_liquidity_scan_progress")
public record LiquidityScanProgress(@TableId(type = IdType.AUTO) Long id, long chainId, String pool, long nextBlock) {}
