package com.cover.entity;

/** Finalized realtime coverage for a factory; independent of historical replay cursors. */
public record LiveScanProgress(Long id, long chainId, String factory, long startBlock, long nextBlock) {}
