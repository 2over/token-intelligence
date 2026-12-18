package com.cover.entity;

public record GraphImportProgress(Long id, long chainId, String factory, String subgraphId,
                                  String deployment, long snapshotBlock, String snapshotHash,
                                  String lastPool, long loadedCount, long expectedCount,
                                  boolean completed) {}
