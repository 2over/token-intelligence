package com.cover.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("uniswap_v3_liquidity_valuation")
public class LiquidityValuation {
    @TableId(type = IdType.AUTO)
    private Long id;

    private long chainId;

    private String factoryName;

    private String txHash;

    private long logIndex;

    private String token0;

    private String token1;

    private Long eventTimestamp;

    private BigDecimal price0Usd;

    private BigDecimal price1Usd;

    private BigDecimal amount0Usd;

    private BigDecimal amount1Usd;

    private BigDecimal totalUsd;

    private String status;

    private String priceData;

    private String message;

    private LocalDateTime nextRetryTime;

    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime createTime;

    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updateTime;

    public LiquidityValuation() {
    }

    public LiquidityValuation(
            Long id,
            long chainId,
            String txHash,
            long logIndex,
            String token0,
            String token1,
            Long eventTimestamp,
            BigDecimal price0Usd,
            BigDecimal price1Usd,
            BigDecimal amount0Usd,
            BigDecimal amount1Usd,
            BigDecimal totalUsd,
            String status,
            String priceData,
            String message,
            LocalDateTime nextRetryTime,
            LocalDateTime createTime,
            LocalDateTime updateTime) {
        this.id = id;
        this.chainId = chainId;
        this.txHash = txHash;
        this.logIndex = logIndex;
        this.token0 = token0;
        this.token1 = token1;
        this.eventTimestamp = eventTimestamp;
        this.price0Usd = price0Usd;
        this.price1Usd = price1Usd;
        this.amount0Usd = amount0Usd;
        this.amount1Usd = amount1Usd;
        this.totalUsd = totalUsd;
        this.status = status;
        this.priceData = priceData;
        this.message = message;
        this.nextRetryTime = nextRetryTime;
        this.createTime = createTime;
        this.updateTime = updateTime;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public long getChainId() {
        return chainId;
    }

    public void setChainId(long chainId) {
        this.chainId = chainId;
    }

    public String getTxHash() {
        return txHash;
    }

    public void setTxHash(String txHash) {
        this.txHash = txHash;
    }

    public long getLogIndex() {
        return logIndex;
    }

    public void setLogIndex(long logIndex) {
        this.logIndex = logIndex;
    }

    public String getToken0() {
        return token0;
    }

    public void setToken0(String token0) {
        this.token0 = token0;
    }

    public String getToken1() {
        return token1;
    }

    public void setToken1(String token1) {
        this.token1 = token1;
    }

    public Long getEventTimestamp() {
        return eventTimestamp;
    }

    public void setEventTimestamp(Long eventTimestamp) {
        this.eventTimestamp = eventTimestamp;
    }

    public BigDecimal getPrice0Usd() {
        return price0Usd;
    }

    public void setPrice0Usd(BigDecimal price0Usd) {
        this.price0Usd = price0Usd;
    }

    public BigDecimal getPrice1Usd() {
        return price1Usd;
    }

    public void setPrice1Usd(BigDecimal price1Usd) {
        this.price1Usd = price1Usd;
    }

    public BigDecimal getAmount0Usd() {
        return amount0Usd;
    }

    public void setAmount0Usd(BigDecimal amount0Usd) {
        this.amount0Usd = amount0Usd;
    }

    public BigDecimal getAmount1Usd() {
        return amount1Usd;
    }

    public void setAmount1Usd(BigDecimal amount1Usd) {
        this.amount1Usd = amount1Usd;
    }

    public BigDecimal getTotalUsd() {
        return totalUsd;
    }

    public void setTotalUsd(BigDecimal totalUsd) {
        this.totalUsd = totalUsd;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getPriceData() {
        return priceData;
    }

    public void setPriceData(String priceData) {
        this.priceData = priceData;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public LocalDateTime getNextRetryTime() {
        return nextRetryTime;
    }

    public void setNextRetryTime(LocalDateTime nextRetryTime) {
        this.nextRetryTime = nextRetryTime;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    public LocalDateTime getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(LocalDateTime updateTime) {
        this.updateTime = updateTime;
    }
    public String getFactoryName() {
        return factoryName;
    }

    public void setFactoryName(String factoryName) {
        this.factoryName = factoryName;
    }
}
