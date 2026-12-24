ALTER TABLE uniswap_v3_liquidity_valuation
    ADD INDEX by_chain_valuation_retry (chain_id, status, next_retry_time, id),
    ALGORITHM=INPLACE, LOCK=NONE;
