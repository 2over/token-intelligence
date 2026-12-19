package com.cover.entity;

import com.baomidou.mybatisplus.annotation.*;

@TableName("uniswap_v3_graph_import_progress")
public record GraphImportProgress(@TableId(type = IdType.AUTO) Long id, long chainId, String factory, String subgraphId,
                                  String deployment, long snapshotBlock, String snapshotHash,
                                  String lastPool, long loadedCount, long expectedCount,
                                  boolean completed) {}
