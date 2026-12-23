package com.cover.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.*;

/** A pool discovered from a creation log or from an indexed pool snapshot. */
@TableName("uniswap_v3_pool_catalog")
public class PoolCatalog {
    @TableId(type = IdType.AUTO)
    private Long id;

    private long chainId;

    private String factoryName;

    private String factory;

    private String pool;

    private String token0;

    private String token1;

    private int fee;

    private long createdBlock;

    private Integer tickSpacing;

    private String source;

    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime createTime;

    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updateTime;

    public PoolCatalog() {
    }

    public PoolCatalog(
            Long id,
            long chainId,
            String factory,
            String pool,
            String token0,
            String token1,
            int fee,
            long createdBlock,
            Integer tickSpacing,
            String source,
            LocalDateTime createTime,
            LocalDateTime updateTime) {
        this.id = id;
        this.chainId = chainId;
        this.factory = factory;
        this.pool = pool;
        this.token0 = token0;
        this.token1 = token1;
        this.fee = fee;
        this.createdBlock = createdBlock;
        this.tickSpacing = tickSpacing;
        this.source = source;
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

    public String getFactory() {
        return factory;
    }

    public void setFactory(String factory) {
        this.factory = factory;
    }

    public String getPool() {
        return pool;
    }

    public void setPool(String pool) {
        this.pool = pool;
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

    public int getFee() {
        return fee;
    }

    public void setFee(int fee) {
        this.fee = fee;
    }

    public long getCreatedBlock() {
        return createdBlock;
    }

    public void setCreatedBlock(long createdBlock) {
        this.createdBlock = createdBlock;
    }

    public Integer getTickSpacing() {
        return tickSpacing;
    }

    public void setTickSpacing(Integer tickSpacing) {
        this.tickSpacing = tickSpacing;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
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
