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

    void saveEvents(SqlSession session, List<LiquidityEvent> events) {
        var mapper = session.getMapper(LiquidityMapper.class);
        for (var event : events) mapper.upsert(event);
    }
}
