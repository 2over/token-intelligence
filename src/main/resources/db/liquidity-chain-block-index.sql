ALTER TABLE uniswap_v3_liquidity_events
    ADD INDEX by_chain_block_log (chain_id, block_number, log_index),
    ALGORITHM=INPLACE, LOCK=NONE;
