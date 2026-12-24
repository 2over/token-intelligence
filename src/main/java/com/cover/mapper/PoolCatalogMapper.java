package com.cover.mapper;

import com.cover.entity.*;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface PoolCatalogMapper extends BaseMapper<PoolCatalog> {
    @Insert("""
            INSERT INTO uniswap_v3_pool_catalog (chain_id,factory,factory_name,pool,token0,token1,fee,created_block,tick_spacing,source)
            VALUES (#{e.chainId},#{e.factory},COALESCE((SELECT NULLIF(dex_name,'') FROM v3_factory_monitor_config
                WHERE chain_id=#{e.chainId} AND factory=#{e.factory}),#{e.factory}),#{e.pool},#{e.token0},#{e.token1},#{e.fee},#{e.createdBlock},#{e.tickSpacing},
                #{e.source})
            ON DUPLICATE KEY UPDATE factory_name=VALUES(factory_name)
            """)
    int upsert(@Param("e") PoolCatalog e);

    @Insert("""
            <script>
            INSERT INTO uniswap_v3_pool_catalog (chain_id,factory,factory_name,pool,token0,token1,fee,created_block,tick_spacing,source)
            VALUES <foreach collection="pools" item="e" separator=",">
              (#{e.chainId},#{e.factory},COALESCE((SELECT NULLIF(dex_name,'') FROM v3_factory_monitor_config
                WHERE chain_id=#{e.chainId} AND factory=#{e.factory}),#{e.factory}),#{e.pool},#{e.token0},#{e.token1},#{e.fee},#{e.createdBlock},#{e.tickSpacing},#{e.source})
            </foreach>
            ON DUPLICATE KEY UPDATE factory_name=VALUES(factory_name)
            </script>
            """)
    int upsertPage(@Param("pools") List<PoolCatalog> pools);

    @Insert("""
            INSERT INTO uniswap_v3_pool_catalog (chain_id,factory,factory_name,pool,token0,token1,fee,created_block,tick_spacing,source)
            VALUES (#{e.chainId},#{e.factory},COALESCE((SELECT NULLIF(dex_name,'') FROM v3_factory_monitor_config
                WHERE chain_id=#{e.chainId} AND factory=#{e.factory}),#{e.factory}),#{e.pool},#{e.token0},#{e.token1},#{e.fee},#{e.createdBlock},#{e.tickSpacing},
                #{e.source})
            ON DUPLICATE KEY UPDATE factory_name=VALUES(factory_name),source='CHAIN_LOG',token0=#{e.token0},token1=#{e.token1},fee=#{e.fee},
                created_block=#{e.createdBlock},tick_spacing=#{e.tickSpacing}
            """)
    int upsertChainLog(@Param("e") PoolCatalog e);

    @Select("""
            SELECT id,chain_id,factory,factory_name,pool,token0,token1,fee,created_block,tick_spacing,source,create_time,update_time
            FROM uniswap_v3_pool_catalog
            WHERE chain_id=#{chainId} AND factory=#{factory}
            """)
    List<PoolCatalog> findPools(@Param("chainId") long chainId, @Param("factory") String factory);

    @Select("""
            SELECT pool, created_block
            FROM uniswap_v3_pool_catalog
            WHERE chain_id=#{chainId} AND factory=#{factory} AND pool > #{after}
            ORDER BY pool
            LIMIT #{limit}
            """)
    List<PoolCatalog> findPoolHeightsPage(@Param("chainId") long chainId, @Param("factory") String factory,
                                         @Param("after") String after, @Param("limit") int limit);

}
