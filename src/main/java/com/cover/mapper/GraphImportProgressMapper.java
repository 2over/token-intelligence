package com.cover.mapper;

import com.cover.entity.*;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface GraphImportProgressMapper extends BaseMapper<GraphImportProgress> {
    @Select("""
            SELECT id,chain_id,factory,factory_name,subgraph_id,deployment,snapshot_block,snapshot_hash,last_pool,loaded_count,
                expected_count,completed,create_time,update_time
            FROM uniswap_v3_graph_import_progress
            WHERE chain_id=#{chainId} AND factory=#{factory} AND subgraph_id=#{subgraphId}
            """)
    GraphImportProgress find(@Param("chainId") long chainId, @Param("factory") String factory, @Param("subgraphId") String subgraphId);

    @Insert("""
            INSERT INTO uniswap_v3_graph_import_progress (chain_id,factory,factory_name,subgraph_id,deployment,snapshot_block,
                snapshot_hash,last_pool,loaded_count,expected_count,completed)
            VALUES (#{e.chainId},#{e.factory},COALESCE((SELECT NULLIF(dex_name,'') FROM v3_factory_monitor_config
                WHERE chain_id=#{e.chainId} AND factory=#{e.factory}),#{e.factory}),#{e.subgraphId},#{e.deployment},#{e.snapshotBlock},#{e.snapshotHash},'',0,
                #{e.expectedCount},false)
            ON DUPLICATE KEY UPDATE factory_name=VALUES(factory_name),deployment=#{e.deployment},snapshot_block=#{e.snapshotBlock},
                snapshot_hash=#{e.snapshotHash},last_pool='',loaded_count=0,expected_count=#{e.expectedCount},
                completed=false
            """)
    int begin(@Param("e") GraphImportProgress e);

    @Update("""
            UPDATE uniswap_v3_graph_import_progress SET last_pool=#{next.lastPool},loaded_count=#{next.loadedCount},
                completed=#{next.completed},factory_name=COALESCE((SELECT NULLIF(dex_name,'') FROM v3_factory_monitor_config
                    WHERE chain_id=#{previous.chainId} AND factory=#{previous.factory}),#{previous.factory})
            WHERE chain_id=#{previous.chainId} AND factory=#{previous.factory} AND subgraph_id=#{previous.subgraphId} AND snapshot_block=#{previous.snapshotBlock} AND snapshot_hash=#{previous.snapshotHash} AND deployment=#{previous.deployment} AND last_pool=#{previous.lastPool} AND loaded_count=#{previous.loadedCount} AND completed=false
            """)
    int advance(@Param("previous") GraphImportProgress previous, @Param("next") GraphImportProgress next);

}
