ALTER TABLE uniswap_v3_liquidity_scan_progress ADD COLUMN create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3);
