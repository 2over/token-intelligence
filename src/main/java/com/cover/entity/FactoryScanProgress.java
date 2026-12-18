package com.cover.entity;

/** A row in uniswap_v3_scan_progress. */
public record FactoryScanProgress(Long id, long chainId, String factory, long startBlock, long nextBlock) {}
