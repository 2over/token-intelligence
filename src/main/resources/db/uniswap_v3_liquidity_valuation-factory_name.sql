ALTER TABLE uniswap_v3_liquidity_valuation
    ADD COLUMN factory_name VARCHAR(64) NULL AFTER chain_id, ALGORITHM=INPLACE, LOCK=SHARED;
