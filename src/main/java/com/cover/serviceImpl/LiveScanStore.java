package com.cover.serviceImpl;

import com.cover.entity.*;
import com.cover.mapper.LiveScanMapper;
import java.sql.SQLException;
import java.util.List;
import org.apache.ibatis.session.SqlSession;

final class LiveScanStore {
    void initialize(SqlSession session) throws SQLException {
        DatabaseSchema.initialize(session);
    }

    LiveScanProgress getOrCreate(SqlSession session, long chainId, String factory, long start) throws SQLException {
        var mapper = session.getMapper(LiveScanMapper.class);
        var progress = mapper.find(chainId, factory);
        if (progress != null) return progress;
        if (start <= 0) {
            Long snapshot = mapper.latestSnapshot(chainId, factory);
            if (snapshot == null) throw new SQLException("No completed Graph snapshot for live monitoring");
            start = snapshot + 1;
        }
        try {
            mapper.create(new LiveScanProgress(null, chainId, factory, start, start, null, null));
            session.commit();
        } catch (RuntimeException e) {
            session.rollback();
            throw e;
        }
        return mapper.find(chainId, factory);
    }

    LiveScanProgress save(SqlSession session, LiveScanProgress progress, long next,
                          List<PoolCreated> created, List<LiquidityEvent> events) throws SQLException {
        try {
            new PoolStore().saveEvents(session, created);
            new LiquidityStore().saveEvents(session, events);
            if (session.getMapper(LiveScanMapper.class).advance(progress, next) != 1) {
                throw new SQLException("Live cursor changed by another process");
            }
            session.commit();
            return new LiveScanProgress(progress.getId(), progress.getChainId(), progress.getFactory(), progress.getStartBlock(), next, null, null);
        } catch (SQLException | RuntimeException e) {
            session.rollback();
            throw e;
        }
    }
}
