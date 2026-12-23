ALTER TABLE uniswap_v3_liquidity_events
    ADD COLUMN factory_name VARCHAR(64) NULL AFTER pool;
