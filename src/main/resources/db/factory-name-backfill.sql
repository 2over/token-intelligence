UPDATE uniswap_v3_pool_created t
LEFT JOIN v3_factory_monitor_config c ON c.chain_id=t.chain_id AND c.factory=t.factory
SET t.factory_name=COALESCE(NULLIF(c.dex_name, ''), t.factory), t.update_time=t.update_time
WHERE NOT (t.factory_name <=> COALESCE(NULLIF(c.dex_name, ''), t.factory));

UPDATE uniswap_v3_scan_progress t
LEFT JOIN v3_factory_monitor_config c ON c.chain_id=t.chain_id AND c.factory=t.factory
SET t.factory_name=COALESCE(NULLIF(c.dex_name, ''), t.factory), t.update_time=t.update_time
WHERE NOT (t.factory_name <=> COALESCE(NULLIF(c.dex_name, ''), t.factory));

UPDATE uniswap_v3_pool_catalog t
LEFT JOIN v3_factory_monitor_config c ON c.chain_id=t.chain_id AND c.factory=t.factory
SET t.factory_name=COALESCE(NULLIF(c.dex_name, ''), t.factory), t.update_time=t.update_time
WHERE NOT (t.factory_name <=> COALESCE(NULLIF(c.dex_name, ''), t.factory));

UPDATE uniswap_v3_graph_import_progress t
LEFT JOIN v3_factory_monitor_config c ON c.chain_id=t.chain_id AND c.factory=t.factory
SET t.factory_name=COALESCE(NULLIF(c.dex_name, ''), t.factory), t.update_time=t.update_time
WHERE NOT (t.factory_name <=> COALESCE(NULLIF(c.dex_name, ''), t.factory));

UPDATE uniswap_v3_live_scan_progress t
LEFT JOIN v3_factory_monitor_config c ON c.chain_id=t.chain_id AND c.factory=t.factory
SET t.factory_name=COALESCE(NULLIF(c.dex_name, ''), t.factory), t.update_time=t.update_time
WHERE NOT (t.factory_name <=> COALESCE(NULLIF(c.dex_name, ''), t.factory));

UPDATE uniswap_v3_liquidity_events t
JOIN uniswap_v3_pool_catalog p ON p.chain_id=t.chain_id AND p.pool=t.pool
LEFT JOIN v3_factory_monitor_config c ON c.chain_id=p.chain_id AND c.factory=p.factory
SET t.factory_name=COALESCE(NULLIF(c.dex_name, ''), p.factory), t.update_time=t.update_time
WHERE NOT (t.factory_name <=> COALESCE(NULLIF(c.dex_name, ''), p.factory));

UPDATE uniswap_v3_liquidity_scan_progress t
JOIN uniswap_v3_pool_catalog p ON p.chain_id=t.chain_id AND p.pool=t.pool
LEFT JOIN v3_factory_monitor_config c ON c.chain_id=p.chain_id AND c.factory=p.factory
SET t.factory_name=COALESCE(NULLIF(c.dex_name, ''), p.factory), t.update_time=t.update_time
WHERE NOT (t.factory_name <=> COALESCE(NULLIF(c.dex_name, ''), p.factory));

UPDATE uniswap_v3_liquidity_valuation t
JOIN uniswap_v3_liquidity_events e ON e.chain_id=t.chain_id AND e.tx_hash=t.tx_hash AND e.log_index=t.log_index
JOIN uniswap_v3_pool_catalog p ON p.chain_id=e.chain_id AND p.pool=e.pool
LEFT JOIN v3_factory_monitor_config c ON c.chain_id=p.chain_id AND c.factory=p.factory
SET t.factory_name=COALESCE(NULLIF(c.dex_name, ''), p.factory), t.update_time=t.update_time
WHERE NOT (t.factory_name <=> COALESCE(NULLIF(c.dex_name, ''), p.factory));
