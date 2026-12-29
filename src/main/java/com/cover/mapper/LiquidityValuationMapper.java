package com.cover.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cover.entity.LiquidityValuation;
import com.cover.entity.LiquidityValuationTask;
import java.util.List;
import org.apache.ibatis.annotations.*;

@Mapper
public interface LiquidityValuationMapper extends BaseMapper<LiquidityValuation> {
    String TASK_FIELDS = """
            SELECT /*+ MAX_EXECUTION_TIME(15000) */ e.id AS event_id, e.chain_id, e.block_number,
                   e.block_hash, e.tx_hash, e.log_index, e.pool, e.event_type,
                   e.amount0, e.amount1, p.token0, p.token1,
                   COALESCE(NULLIF(c.dex_name, ''), p.factory) AS dex_name
            """;
    String POOL_JOIN = """
            JOIN uniswap_v3_pool_catalog p ON p.chain_id=e.chain_id AND p.pool=e.pool
            LEFT JOIN v3_factory_monitor_config c ON c.chain_id=p.chain_id AND c.factory=p.factory
            """;

    @Select("SELECT COALESCE(MAX(id),0) FROM uniswap_v3_liquidity_events")
    long maxEventId();

    String PENDING = TASK_FIELDS + """
            FROM uniswap_v3_liquidity_events e FORCE INDEX (PRIMARY)
            """ + POOL_JOIN + """
            LEFT JOIN uniswap_v3_liquidity_valuation v
              ON v.chain_id=e.chain_id AND v.tx_hash=e.tx_hash AND v.log_index=e.log_index
            WHERE e.chain_id=56 AND e.id>#{afterId} AND e.id<=#{endId} AND v.id IS NULL
            """;
    String FACTORY_FILTER = " AND p.factory=#{factory} AND c.enabled=1 ";
    String PENDING_ORDER = " ORDER BY e.id LIMIT #{limit}";

    @Select(PENDING + PENDING_ORDER)
    List<LiquidityValuationTask> pending(@Param("afterId") long afterId, @Param("endId") long endId,
                                        @Param("limit") int limit);

    @Select(PENDING + FACTORY_FILTER + PENDING_ORDER)
    List<LiquidityValuationTask> pendingForFactory(@Param("afterId") long afterId, @Param("endId") long endId,
                                                  @Param("limit") int limit, @Param("factory") String factory);

    // Filter before LIMIT so retries belonging to other factories cannot starve the selected one.
    @Select(TASK_FIELDS + """
            FROM uniswap_v3_liquidity_valuation v FORCE INDEX (by_chain_valuation_retry)
            JOIN uniswap_v3_liquidity_events e
              ON e.chain_id=v.chain_id AND e.tx_hash=v.tx_hash AND e.log_index=v.log_index
            """ + POOL_JOIN + """
            WHERE v.chain_id=56 AND v.status IN ('PENDING_PRICE','RETRY')
              AND v.next_retry_time<=CURRENT_TIMESTAMP(3)
            """ + FACTORY_FILTER + " ORDER BY v.next_retry_time, v.id LIMIT 5")
    List<LiquidityValuationTask> dueRetriesForFactory(@Param("factory") String factory);

    @Select(TASK_FIELDS + """
            FROM (
                (SELECT id, next_retry_time FROM uniswap_v3_liquidity_valuation FORCE INDEX (by_chain_valuation_retry)
                 WHERE chain_id=56 AND status='PENDING_PRICE' AND next_retry_time<=CURRENT_TIMESTAMP(3)
                 ORDER BY next_retry_time, id LIMIT 5)
                UNION ALL
                (SELECT id, next_retry_time FROM uniswap_v3_liquidity_valuation FORCE INDEX (by_chain_valuation_retry)
                 WHERE chain_id=56 AND status='RETRY' AND next_retry_time<=CURRENT_TIMESTAMP(3)
                 ORDER BY next_retry_time, id LIMIT 5)
                ORDER BY next_retry_time, id LIMIT 5
            ) due
            JOIN uniswap_v3_liquidity_valuation v ON v.id=due.id
            JOIN uniswap_v3_liquidity_events e
              ON e.chain_id=v.chain_id AND e.tx_hash=v.tx_hash AND e.log_index=v.log_index
            """ + POOL_JOIN + """
            ORDER BY due.next_retry_time, due.id
            """)
    List<LiquidityValuationTask> dueRetries();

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
