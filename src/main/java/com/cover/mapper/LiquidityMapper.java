package com.cover.mapper;

import com.cover.entity.*;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface LiquidityMapper extends BaseMapper<LiquidityEvent> {
    @Insert("""
            INSERT INTO uniswap_v3_liquidity_events (chain_id,pool,factory_name,block_number,block_hash,tx_hash,log_index,event_type,
                sender,owner,tick_lower,tick_upper,liquidity,amount0,amount1)
            VALUES (#{e.chainId},#{e.pool},(SELECT COALESCE(NULLIF(c.dex_name,''),p.factory) FROM uniswap_v3_pool_catalog p
                LEFT JOIN v3_factory_monitor_config c ON c.chain_id=p.chain_id AND c.factory=p.factory
                WHERE p.chain_id=#{e.chainId} AND p.pool=#{e.pool}),#{e.blockNumber},#{e.blockHash},#{e.txHash},#{e.logIndex},#{e.eventType},
                #{e.sender},#{e.owner},#{e.tickLower},#{e.tickUpper},#{e.liquidity},#{e.amount0},#{e.amount1})
            ON DUPLICATE KEY UPDATE factory_name=COALESCE(VALUES(factory_name),uniswap_v3_liquidity_events.factory_name)
            """)
    int upsert(@Param("e") LiquidityEvent e);

}
