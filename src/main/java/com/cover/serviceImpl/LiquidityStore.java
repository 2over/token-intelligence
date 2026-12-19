package com.cover.serviceImpl;

import com.cover.entity.*;
import com.cover.mapper.*;
import java.sql.SQLException;
import java.util.List;
import org.apache.ibatis.session.SqlSession;

final class LiquidityStore {
    void initialize(SqlSession session) throws SQLException {
        DatabaseSchema.initialize(session);
    }

    List<LiquidityScanProgress> pending(SqlSession session, long chainId, String factory, long finalized) {
        return session.getMapper(LiquidityScanProgressMapper.class).pending(chainId, factory, finalized);
    }

    void save(SqlSession session, List<LiquidityScanProgress> progress, List<LiquidityEvent> events) {
        try {
            saveEvents(session, events);
            var mapper = session.getMapper(LiquidityScanProgressMapper.class);
            for (var cursor : progress) mapper.upsert(cursor);
            session.commit();
        } catch (RuntimeException e) {
            session.rollback();
            throw e;
        }
    }

    void saveEvents(SqlSession session, List<LiquidityEvent> events) {
        var mapper = session.getMapper(LiquidityMapper.class);
        for (var event : events) mapper.upsert(event);
    }
}
