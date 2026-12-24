package com.cover.serviceImpl;

import com.cover.entity.*;
import com.cover.mapper.*;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.ibatis.session.SqlSession;

final class PoolCatalogStore {
    private static final int LOAD_PAGE_SIZE = 5_000;

    Map<String, Long> loadPoolHeights(SqlSession session, long chainId, String factory, String dexName)
            throws InterruptedException, SQLException {
        Map<String, Long> pools = new ConcurrentHashMap<>();
        var mapper = session.getMapper(PoolCatalogMapper.class);
        String last = "";
        while (true) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException("Pool catalog loading cancelled");
            var page = mapper.findPoolHeightsPage(chainId, factory, last, LOAD_PAGE_SIZE);
            for (var row : page) {
                String address = row.getPool().toLowerCase(Locale.ROOT);
                if (address.compareTo(last) <= 0) throw new SQLException("Pool catalog page is not ordered: " + address);
                pools.put(address, row.getCreatedBlock());
                last = address;
            }
            if (!page.isEmpty()) System.out.printf("[%s][池目录加载] 已加载 %d 个池%n", dexName, pools.size());
            if (page.size() < LOAD_PAGE_SIZE) break;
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
