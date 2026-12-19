package com.cover.entity;

import com.baomidou.mybatisplus.annotation.*;

/** Finalized realtime coverage for a factory; independent of historical replay cursors. */
@TableName("uniswap_v3_live_scan_progress")
public record LiveScanProgress(@TableId(type = IdType.AUTO) Long id, long chainId, String factory, long startBlock, long nextBlock) {}
