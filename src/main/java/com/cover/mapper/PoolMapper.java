package com.cover.mapper;

import com.cover.entity.*;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface PoolMapper extends BaseMapper<PoolCreated> {
    @Insert("""
            INSERT INTO uniswap_v3_pool_created (chain_id,factory,factory_name,block_number,block_hash,tx_hash,log_index,token0,token1,
                fee,tick_spacing,pool)
            VALUES (#{e.chainId},#{e.factory},COALESCE((SELECT NULLIF(dex_name,'') FROM v3_factory_monitor_config
                WHERE chain_id=#{e.chainId} AND factory=#{e.factory}),#{e.factory}),#{e.blockNumber},#{e.blockHash},#{e.txHash},#{e.logIndex},#{e.token0},
                #{e.token1},#{e.fee},#{e.tickSpacing},#{e.pool})
            ON DUPLICATE KEY UPDATE factory_name=VALUES(factory_name)
            """)
    int upsert(@Param("e") PoolCreated e);

}
