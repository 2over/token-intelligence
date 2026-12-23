package com.cover.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cover.entity.LiquidityValuation;
import com.cover.entity.LiquidityValuationTask;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface LiquidityValuationMapper extends BaseMapper<LiquidityValuation> {
    @Select("""
            SELECT e.chain_id, e.block_number, e.block_hash, e.tx_hash, e.log_index, e.pool, e.event_type,
                   e.amount0, e.amount1, p.token0, p.token1,
                   COALESCE(NULLIF(c.dex_name, ''), p.factory) AS dex_name
            FROM uniswap_v3_liquidity_events e
            JOIN uniswap_v3_pool_catalog p ON p.chain_id=e.chain_id AND p.pool=e.pool
            LEFT JOIN v3_factory_monitor_config c ON c.chain_id=p.chain_id AND c.factory=p.factory
            LEFT JOIN uniswap_v3_liquidity_valuation v
              ON v.chain_id=e.chain_id AND v.tx_hash=e.tx_hash AND v.log_index=e.log_index
            WHERE e.chain_id=56 AND (v.id IS NULL OR (v.status!='VALUED' AND v.next_retry_time<=CURRENT_TIMESTAMP(3)))
            ORDER BY e.block_number, e.log_index
            LIMIT 20
            """)
    List<LiquidityValuationTask> pending();

    @Insert("""
            INSERT INTO uniswap_v3_liquidity_valuation
              (chain_id,factory_name,tx_hash,log_index,token0,token1,event_timestamp,price0_usd,price1_usd,amount0_usd,amount1_usd,
               total_usd,status,price_data,message,next_retry_time)
            VALUES (#{e.chainId},#{e.factoryName},#{e.txHash},#{e.logIndex},#{e.token0},#{e.token1},#{e.eventTimestamp},#{e.price0Usd},#{e.price1Usd},
                    #{e.amount0Usd},#{e.amount1Usd},#{e.totalUsd},#{e.status},#{e.priceData},#{e.message},
                    #{e.nextRetryTime})
            ON DUPLICATE KEY UPDATE factory_name=COALESCE(#{e.factoryName},factory_name),token0=#{e.token0},token1=#{e.token1},event_timestamp=#{e.eventTimestamp},
              price0_usd=#{e.price0Usd},price1_usd=#{e.price1Usd},amount0_usd=#{e.amount0Usd},
              amount1_usd=#{e.amount1Usd},total_usd=#{e.totalUsd},status=#{e.status},
              price_data=#{e.priceData},message=#{e.message},next_retry_time=#{e.nextRetryTime}
            """)
    int upsert(@Param("e") LiquidityValuation valuation);
}
