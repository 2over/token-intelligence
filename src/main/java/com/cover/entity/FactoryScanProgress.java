package com.cover.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.*;

/** A row in uniswap_v3_scan_progress. */
@TableName("uniswap_v3_scan_progress")
public record FactoryScanProgress(@TableId(type = IdType.AUTO) Long id, long chainId, String factory, long startBlock, long nextBlock,
        @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER) LocalDateTime createTime,
        @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER) LocalDateTime updateTime) {}
