ALTER TABLE uniswap_v3_liquidity_valuation
    ADD COLUMN token0 CHAR(42) NULL AFTER log_index;
