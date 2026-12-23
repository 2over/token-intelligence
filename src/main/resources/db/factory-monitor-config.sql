CREATE TABLE IF NOT EXISTS v3_factory_monitor_config (
    id BIGINT NOT NULL AUTO_INCREMENT,
    chain_id BIGINT NOT NULL,
    factory CHAR(42) NOT NULL,
    dex_name VARCHAR(64) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    start_block BIGINT NOT NULL DEFAULT -1,
    graph_subgraph_id VARCHAR(128) NULL,
    history_source VARCHAR(8) NOT NULL DEFAULT 'GRAPH',
    history_start_block BIGINT NULL,
    create_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    update_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_monitor_factory (chain_id, factory)
) ENGINE=InnoDB;
