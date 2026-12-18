package com.cover.entity;

/** A row in uniswap_v3_liquidity_scan_progress, or a pending pool's initial cursor. */
public record LiquidityScanProgress(Long id, long chainId, String pool, long nextBlock) {}
