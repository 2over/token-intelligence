ALTER TABLE uniswap_v3_graph_import_progress
    ADD COLUMN factory_name VARCHAR(64) NULL AFTER factory;
