package com.cover.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.*;

@TableName("uniswap_v3_graph_import_progress")
public class GraphImportProgress {
    @TableId(type = IdType.AUTO)
    private Long id;

    private long chainId;

    private String factoryName;

    private String factory;

    private String subgraphId;

    private String deployment;

    private long snapshotBlock;

    private String snapshotHash;

    private String lastPool;

    private long loadedCount;

    private long expectedCount;

    private boolean completed;

    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime createTime;

    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updateTime;

    public GraphImportProgress() {
    }

    public GraphImportProgress(
            Long id,
            long chainId,
            String factory,
            String subgraphId,
            String deployment,
            long snapshotBlock,
            String snapshotHash,
            String lastPool,
            long loadedCount,
            long expectedCount,
            boolean completed,
            LocalDateTime createTime,
            LocalDateTime updateTime) {
        this.id = id;
        this.chainId = chainId;
        this.factory = factory;
        this.subgraphId = subgraphId;
        this.deployment = deployment;
        this.snapshotBlock = snapshotBlock;
        this.snapshotHash = snapshotHash;
        this.lastPool = lastPool;
        this.loadedCount = loadedCount;
        this.expectedCount = expectedCount;
        this.completed = completed;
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

    public String getSubgraphId() {
        return subgraphId;
    }

    public void setSubgraphId(String subgraphId) {
        this.subgraphId = subgraphId;
    }

    public String getDeployment() {
        return deployment;
    }

    public void setDeployment(String deployment) {
        this.deployment = deployment;
    }

    public long getSnapshotBlock() {
        return snapshotBlock;
    }

    public void setSnapshotBlock(long snapshotBlock) {
        this.snapshotBlock = snapshotBlock;
    }

    public String getSnapshotHash() {
        return snapshotHash;
    }

    public void setSnapshotHash(String snapshotHash) {
        this.snapshotHash = snapshotHash;
    }

    public String getLastPool() {
        return lastPool;
    }

    public void setLastPool(String lastPool) {
        this.lastPool = lastPool;
    }

    public long getLoadedCount() {
        return loadedCount;
    }

    public void setLoadedCount(long loadedCount) {
        this.loadedCount = loadedCount;
    }

    public long getExpectedCount() {
        return expectedCount;
    }

    public void setExpectedCount(long expectedCount) {
        this.expectedCount = expectedCount;
    }

    public boolean isCompleted() {
        return completed;
    }

    public void setCompleted(boolean completed) {
        this.completed = completed;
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
