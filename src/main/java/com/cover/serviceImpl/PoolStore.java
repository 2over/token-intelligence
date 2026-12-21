package com.cover.serviceImpl;

import com.cover.entity.*;
import com.cover.mapper.*;
import java.sql.SQLException;
import java.util.List;
import org.apache.ibatis.session.SqlSession;

final class PoolStore {
    void initialize(SqlSession session) throws SQLException {
        DatabaseSchema.initialize(session);
    }

    FactoryScanProgress findProgress(SqlSession session, long chainId, String factory, long start) {
        var progress = session.getMapper(FactoryScanProgressMapper.class).find(chainId, factory, start);
        return progress == null ? new FactoryScanProgress(null, chainId, factory, start, start, null, null) : progress;
    }

    void save(SqlSession session, FactoryScanProgress progress, List<PoolCreated> pools) {
        try {
            saveEvents(session, pools);
            session.getMapper(FactoryScanProgressMapper.class).upsert(progress);
            session.commit();
        } catch (RuntimeException e) {
            session.rollback();
            throw e;
        }
    }

    void saveEvents(SqlSession session, List<PoolCreated> pools) {
        var mapper = session.getMapper(PoolMapper.class);
        var catalog = session.getMapper(PoolCatalogMapper.class);
        for (PoolCreated pool : pools) {
            mapper.upsert(pool);
            catalog.upsertChainLog(new PoolCatalog(null, pool.getChainId(), pool.getFactory(), pool.getPool(),
                    pool.getToken0(), pool.getToken1(), pool.getFee(), pool.getBlockNumber(), pool.getTickSpacing(), "CHAIN_LOG", null, null));
        }
    }
}
