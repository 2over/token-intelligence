package com.cover.serviceImpl;

import com.cover.entity.*;
import com.cover.mapper.*;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.ibatis.session.SqlSession;

final class PoolCatalogStore {
    Map<String, Long> loadPoolHeights(SqlSession session, long chainId, String factory) {
        Map<String, Long> pools = new HashMap<>();
        for (var pool : session.getMapper(PoolCatalogMapper.class).findPools(chainId, factory)) {
            pools.put(pool.getPool().toLowerCase(Locale.ROOT), pool.getCreatedBlock());
        }
        return pools;
    }

    GraphImportProgress findProgress(SqlSession session, long chainId, String factory, String subgraph) {
        return session.getMapper(GraphImportProgressMapper.class).find(chainId, factory, subgraph);
    }

    void begin(SqlSession session, GraphImportProgress progress) {
        try {
            session.getMapper(GraphImportProgressMapper.class).begin(progress);
            session.commit();
        } catch (RuntimeException e) {
            session.rollback();
            throw e;
        }
    }

    void savePage(SqlSession session, GraphImportProgress previous, GraphImportProgress next,
                  List<PoolCatalog> pools) throws SQLException {
        try {
            var mapper = session.getMapper(PoolCatalogMapper.class);
            if (!pools.isEmpty()) mapper.upsertPage(pools);
            if (session.getMapper(GraphImportProgressMapper.class).advance(previous, next) != 1) {
                throw new SQLException("Graph import progress changed by another process");
            }
            session.commit();
        } catch (SQLException | RuntimeException e) {
            session.rollback();
            throw e;
        }
    }
}
