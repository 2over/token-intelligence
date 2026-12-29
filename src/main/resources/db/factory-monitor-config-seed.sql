INSERT INTO v3_factory_monitor_config (chain_id, factory, dex_name, enabled, start_block, graph_subgraph_id, history_source, history_start_block)
VALUES
    (56, '0xdb1d10011ad0ff90774d0c6bb92e5c5c8b4461f7', 'Uniswap V3', TRUE, 0, '7XgdLW3bts4HktCYsu9dy8bEnuiNeZuftcuK3Aj4JXYV', 'GRAPH', 26324014),
    (56, '0x0bfbcf9fa4f9c56b0f40a671ad40e0805a091865', 'PancakeSwap V3', TRUE, 0, '78EUqzJmEVJsAKvWghn7qotf9LVGqcTQxJhT5z84ZmgJ', 'MESSARI', 26000000),
    (56, '0x126555dd55a39328f69400d6ae4f782bd4c34abb', 'SushiSwap V3', TRUE, 0, NULL, 'SQD', 26976538)
ON DUPLICATE KEY UPDATE id=v3_factory_monitor_config.id;
