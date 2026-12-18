package com.cover.entity;

/** A pool discovered from a creation log or from an indexed pool snapshot. */
public record PoolCatalog(Long id, long chainId, String factory, String pool, String token0,
                          String token1, int fee, long createdBlock, Integer tickSpacing,
                          String source) {}
