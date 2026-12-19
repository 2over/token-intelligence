package com.cover.mapper;

import com.cover.entity.*;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface LiveScanMapper extends BaseMapper<LiveScanProgress> {
    @Select("""
            SELECT id,chain_id,factory,start_block,next_block,create_time,update_time
            FROM uniswap_v3_live_scan_progress
            WHERE chain_id=#{chainId} AND factory=#{factory}
            """)
    LiveScanProgress find(@Param("chainId") long chainId, @Param("factory") String factory);

    @Select("""
            SELECT MAX(snapshot_block)
            FROM uniswap_v3_graph_import_progress
            WHERE chain_id=#{chainId} AND factory=#{factory} AND completed=true
            """)
    Long latestSnapshot(@Param("chainId") long chainId, @Param("factory") String factory);

    @Insert("""
            INSERT INTO uniswap_v3_live_scan_progress (chain_id,factory,start_block,next_block)
            VALUES (#{e.chainId},#{e.factory},#{e.startBlock},#{e.nextBlock})
            ON DUPLICATE KEY UPDATE id=uniswap_v3_live_scan_progress.id
            """)
    int create(@Param("e") LiveScanProgress e);

    @Update("""
            UPDATE uniswap_v3_live_scan_progress SET next_block=#{next}
            WHERE id=#{previous.id} AND next_block=#{previous.nextBlock}
            """)
    int advance(@Param("previous") LiveScanProgress previous, @Param("next") long next);

}
