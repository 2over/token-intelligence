package com.cover.config;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.cover.mapper.*;
import java.io.IOException;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;

public final class DatabaseSession {
    private static SqlSessionFactory factory;
    private DatabaseSession() {}

    public static synchronized SqlSession open() throws IOException {
        if (factory == null) {
            var mysql = ApplicationConfig.section("mysql");
            var dataSource = new UnpooledDataSource("com.mysql.cj.jdbc.Driver",
                    ApplicationConfig.requiredString(mysql, "mysql", "url"),
                    ApplicationConfig.requiredString(mysql, "mysql", "username"),
                    ApplicationConfig.requiredString(mysql, "mysql", "password"));
            var configuration = new MybatisConfiguration();
            configuration.setEnvironment(new Environment("local", new JdbcTransactionFactory(), dataSource));
            configuration.setMapUnderscoreToCamelCase(true);
            configuration.setArgNameBasedConstructorAutoMapping(true);
            configuration.setLocalCacheScope(org.apache.ibatis.session.LocalCacheScope.STATEMENT);
            configuration.addMapper(PoolMapper.class);
            configuration.addMapper(PoolCatalogMapper.class);
            configuration.addMapper(FactoryScanProgressMapper.class);
            configuration.addMapper(GraphImportProgressMapper.class);
            configuration.addMapper(LiquidityMapper.class);
            configuration.addMapper(LiquidityScanProgressMapper.class);
            configuration.addMapper(LiveScanMapper.class);
            configuration.addMapper(LiquidityValuationMapper.class);
            factory = new MybatisSqlSessionFactoryBuilder().build(configuration);
        }
        // A session owns one JDBC connection. Services explicitly commit related writes together.
        return factory.openSession(false);
    }
}
