ALTER TABLE uniswap_v3_liquidity_scan_progress
    ADD COLUMN factory_name VARCHAR(64) NULL AFTER pool;
