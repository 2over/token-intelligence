package com.cover.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.*;

/** A pool discovered from a creation log or from an indexed pool snapshot. */
@TableName("uniswap_v3_pool_catalog")
public record PoolCatalog(@TableId(type = IdType.AUTO) Long id, long chainId, String factory, String pool, String token0,
                          String token1, int fee, long createdBlock, Integer tickSpacing,
                          String source,
        @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER) LocalDateTime createTime,
        @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER) LocalDateTime updateTime) {}
