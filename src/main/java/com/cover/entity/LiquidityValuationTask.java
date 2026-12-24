package com.cover.entity;

import java.math.BigInteger;

/** Confirmed liquidity event joined to its pool's two token addresses. */
public class LiquidityValuationTask {
    private long eventId;
    private long chainId;

    private long blockNumber;

    private String blockHash;

    private String txHash;

    private long logIndex;

    private String pool;

    private String eventType;

    private BigInteger amount0;

    private BigInteger amount1;

    private String token0;

    private String token1;

    private String dexName;

    public LiquidityValuationTask() {
    }

    public LiquidityValuationTask(
            long chainId,
            long blockNumber,
            String blockHash,
            String txHash,
            long logIndex,
            String pool,
            String eventType,
            BigInteger amount0,
            BigInteger amount1,
            String token0,
            String token1) {
        this.chainId = chainId;
        this.blockNumber = blockNumber;
        this.blockHash = blockHash;
        this.txHash = txHash;
        this.logIndex = logIndex;
        this.pool = pool;
        this.eventType = eventType;
        this.amount0 = amount0;
        this.amount1 = amount1;
        this.token0 = token0;
        this.token1 = token1;
    }

    public long getChainId() {
        return chainId;
    }

    public long getEventId() {
        return eventId;
    }

    public void setEventId(long eventId) {
        this.eventId = eventId;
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

    public String getDexName() {
        return dexName;
    }

    public void setDexName(String dexName) {
        this.dexName = dexName;
    }
}
