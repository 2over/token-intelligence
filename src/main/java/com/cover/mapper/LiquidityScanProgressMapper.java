package com.cover.mapper;

import com.cover.entity.*;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface LiquidityScanProgressMapper extends BaseMapper<LiquidityScanProgress> {
    @Select("""
            SELECT MAX(s.id) AS id,#{chainId} AS chain_id,p.pool, MAX(p.factory_name) AS factory_name, COALESCE(MAX(s.next_block),
                MIN(p.created_block)) AS next_block, MAX(s.create_time) AS create_time, MAX(s.update_time) AS update_time
            FROM uniswap_v3_pool_catalog p
            LEFT JOIN uniswap_v3_liquidity_scan_progress s ON s.chain_id=p.chain_id AND s.pool=p.pool
            WHERE p.chain_id=#{chainId} AND p.factory=#{factory}
            GROUP BY p.pool
            HAVING next_block<=#{finalized}
            ORDER BY (MAX(s.next_block) IS NOT NULL),next_block,p.pool
            LIMIT 20
            """)
    List<LiquidityScanProgress> pending(@Param("chainId") long chainId, @Param("factory") String factory, @Param("finalized") long finalized);

    @Insert("""
            INSERT INTO uniswap_v3_liquidity_scan_progress (chain_id,pool,factory_name,next_block)
            VALUES (#{e.chainId},#{e.pool},(SELECT COALESCE(NULLIF(c.dex_name,''),p.factory) FROM uniswap_v3_pool_catalog p
                LEFT JOIN v3_factory_monitor_config c ON c.chain_id=p.chain_id AND c.factory=p.factory
                WHERE p.chain_id=#{e.chainId} AND p.pool=#{e.pool}),#{e.nextBlock})
            ON DUPLICATE KEY UPDATE factory_name=COALESCE(VALUES(factory_name),uniswap_v3_liquidity_scan_progress.factory_name),
                next_block=GREATEST(next_block,#{e.nextBlock})
            """)
    int upsert(@Param("e") LiquidityScanProgress e);

}
