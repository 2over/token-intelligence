ALTER TABLE uniswap_v3_liquidity_valuation
    ADD COLUMN token1 CHAR(42) NULL AFTER token0;
