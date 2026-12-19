package com.cover.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("uniswap_v3_liquidity_valuation")
public record LiquidityValuation(@TableId(type = IdType.AUTO) Long id, long chainId,
                                 String txHash, long logIndex, Long eventTimestamp,
                                 BigDecimal price0Usd, BigDecimal price1Usd,
                                 BigDecimal amount0Usd, BigDecimal amount1Usd, BigDecimal totalUsd,
                                 String status, String priceData, String message, LocalDateTime nextRetryTime,
        @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER) LocalDateTime createTime,
        @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER) LocalDateTime updateTime) {}
