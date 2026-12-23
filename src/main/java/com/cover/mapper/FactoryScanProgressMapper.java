package com.cover.mapper;

import com.cover.entity.*;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface FactoryScanProgressMapper extends BaseMapper<FactoryScanProgress> {
    @Select("""
            SELECT id,chain_id,factory,factory_name,start_block,next_block,create_time,update_time
            FROM uniswap_v3_scan_progress
            WHERE chain_id=#{chainId} AND factory=#{factory} AND start_block=#{start}
            """)
    FactoryScanProgress find(@Param("chainId") long chainId, @Param("factory") String factory, @Param("start") long start);

    @Insert("""
            INSERT INTO uniswap_v3_scan_progress (chain_id,factory,factory_name,start_block,next_block)
            VALUES (#{e.chainId},#{e.factory},COALESCE((SELECT NULLIF(dex_name,'') FROM v3_factory_monitor_config
                WHERE chain_id=#{e.chainId} AND factory=#{e.factory}),#{e.factory}),#{e.startBlock},#{e.nextBlock})
            ON DUPLICATE KEY UPDATE factory_name=VALUES(factory_name),next_block=GREATEST(next_block,#{e.nextBlock})
            """)
    int upsert(@Param("e") FactoryScanProgress e);

}
