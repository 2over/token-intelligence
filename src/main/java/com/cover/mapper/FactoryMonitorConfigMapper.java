package com.cover.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cover.entity.FactoryMonitorConfig;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface FactoryMonitorConfigMapper extends BaseMapper<FactoryMonitorConfig> {
    @Select("""
            SELECT id,chain_id,factory,dex_name,enabled,start_block,graph_subgraph_id,
                   history_source,history_start_block,create_time,update_time
            FROM v3_factory_monitor_config WHERE chain_id=#{chainId} AND enabled=1 ORDER BY id
            """)
    List<FactoryMonitorConfig> enabled(@Param("chainId") long chainId);

    @Select("""
            SELECT id,chain_id,factory,dex_name,enabled,start_block,graph_subgraph_id,
                   history_source,history_start_block,create_time,update_time
            FROM v3_factory_monitor_config WHERE chain_id=#{chainId} AND factory=#{factory}
            """)
    FactoryMonitorConfig find(@Param("chainId") long chainId, @Param("factory") String factory);

    @Select("SELECT IS_USED_LOCK(#{name})")
    Long historyLockOwner(@Param("name") String name);

    @Select("SELECT GET_LOCK(#{name}, 0)")
    Integer acquireHistoryLock(@Param("name") String name);

    @Select("SELECT RELEASE_LOCK(#{name})")
    Integer releaseHistoryLock(@Param("name") String name);
}
