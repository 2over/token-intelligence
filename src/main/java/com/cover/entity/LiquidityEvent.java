package com.cover.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.*;

import java.math.BigInteger;

/** A row in uniswap_v3_liquidity_events. */
@TableName("uniswap_v3_liquidity_events")
public class LiquidityEvent {
    @TableId(type = IdType.AUTO)
    private Long id;

    private long chainId;

    private String factoryName;

    private long blockNumber;

    private String blockHash;

    private String txHash;

    private long logIndex;

    private String pool;

    private String eventType;

    private String sender;

    private String owner;

    private int tickLower;

    private int tickUpper;

    private BigInteger liquidity;

    private BigInteger amount0;

    private BigInteger amount1;

    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime createTime;

    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updateTime;

    public LiquidityEvent() {
    }

    public LiquidityEvent(
            Long id,
            long chainId,
            long blockNumber,
            String blockHash,
            String txHash,
            long logIndex,
            String pool,
            String eventType,
            String sender,
            String owner,
            int tickLower,
            int tickUpper,
            BigInteger liquidity,
            BigInteger amount0,
            BigInteger amount1,
            LocalDateTime createTime,
            LocalDateTime updateTime) {
        this.id = id;
        this.chainId = chainId;
        this.blockNumber = blockNumber;
        this.blockHash = blockHash;
        this.txHash = txHash;
        this.logIndex = logIndex;
        this.pool = pool;
        this.eventType = eventType;
        this.sender = sender;
        this.owner = owner;
        this.tickLower = tickLower;
        this.tickUpper = tickUpper;
        this.liquidity = liquidity;
        this.amount0 = amount0;
        this.amount1 = amount1;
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

    public long getBlockNumber() {
        return blockNumber;
    }

    public void setBlockNumber(long blockNumber) {
        this.blockNumber = blockNumber;
    }

    public String getBlockHash() {
        return blockHash;
    }

    public void setBlockHash(String blockHash) {
        this.blockHash = blockHash;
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

    public String getPool() {
        return pool;
    }

    public void setPool(String pool) {
        this.pool = pool;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getSender() {
        return sender;
    }

    public void setSender(String sender) {
        this.sender = sender;
    }

    public String getOwner() {
        return owner;
    }

    public void setOwner(String owner) {
        this.owner = owner;
    }

    public int getTickLower() {
        return tickLower;
    }

    public void setTickLower(int tickLower) {
        this.tickLower = tickLower;
    }

    public int getTickUpper() {
        return tickUpper;
    }

    public void setTickUpper(int tickUpper) {
        this.tickUpper = tickUpper;
    }

    public BigInteger getLiquidity() {
        return liquidity;
    }

    public void setLiquidity(BigInteger liquidity) {
        this.liquidity = liquidity;
    }

    public BigInteger getAmount0() {
        return amount0;
    }

    public void setAmount0(BigInteger amount0) {
        this.amount0 = amount0;
    }

    public BigInteger getAmount1() {
        return amount1;
    }

    public void setAmount1(BigInteger amount1) {
        this.amount1 = amount1;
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
