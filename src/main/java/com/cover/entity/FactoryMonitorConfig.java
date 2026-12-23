package com.cover.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.LocalDateTime;

@TableName("v3_factory_monitor_config")
public class FactoryMonitorConfig {
    @TableId(type = IdType.AUTO)
    private Long id;
    private long chainId;
    private String factory;
    private String dexName;
    private boolean enabled;
    private long startBlock;
    private String graphSubgraphId;
    private String historySource;
    private Long historyStartBlock;
    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime createTime;
    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updateTime;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public long getChainId() { return chainId; }
    public void setChainId(long chainId) { this.chainId = chainId; }
    public String getFactory() { return factory; }
    public void setFactory(String factory) { this.factory = factory; }
    public String getDexName() { return dexName; }
    public void setDexName(String dexName) { this.dexName = dexName; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public long getStartBlock() { return startBlock; }
    public void setStartBlock(long startBlock) { this.startBlock = startBlock; }
    public String getGraphSubgraphId() { return graphSubgraphId; }
    public void setGraphSubgraphId(String graphSubgraphId) { this.graphSubgraphId = graphSubgraphId; }
    public String getHistorySource() { return historySource; }
    public void setHistorySource(String historySource) { this.historySource = historySource; }
    public Long getHistoryStartBlock() { return historyStartBlock; }
    public void setHistoryStartBlock(Long historyStartBlock) { this.historyStartBlock = historyStartBlock; }
    public LocalDateTime getCreateTime() { return createTime; }
    public void setCreateTime(LocalDateTime createTime) { this.createTime = createTime; }
    public LocalDateTime getUpdateTime() { return updateTime; }
    public void setUpdateTime(LocalDateTime updateTime) { this.updateTime = updateTime; }
}
