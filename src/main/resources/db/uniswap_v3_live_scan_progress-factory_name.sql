ALTER TABLE uniswap_v3_live_scan_progress
    ADD COLUMN factory_name VARCHAR(64) NULL AFTER factory;
