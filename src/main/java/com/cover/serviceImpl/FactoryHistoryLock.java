package com.cover.serviceImpl;

import com.cover.mapper.FactoryMonitorConfigMapper;
import org.apache.ibatis.session.SqlSession;

/** Connection-scoped lock held by the same database session that commits history pages. */
final class FactoryHistoryLock implements AutoCloseable {
    private final SqlSession session;
    private final String name;

    static String name(long chainId, String factory) {
        return "v3_history:" + chainId + ":" + factory;
    }

    FactoryHistoryLock(SqlSession session, long chainId, String factory) {
        this.session = session;
        name = name(chainId, factory);
        var mapper = session.getMapper(FactoryMonitorConfigMapper.class);
        if (!Integer.valueOf(1).equals(mapper.acquireHistoryLock(name))) {
            throw new IllegalStateException("该 Factory 已有历史导入任务运行: " + factory);
        }
    }

    @Override
    public void close() {
        session.getMapper(FactoryMonitorConfigMapper.class).releaseHistoryLock(name);
    }
}
