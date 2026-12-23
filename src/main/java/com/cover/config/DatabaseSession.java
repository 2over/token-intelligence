package com.cover.config;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.cover.mapper.*;
import java.io.IOException;
import com.alibaba.druid.pool.DruidDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;

public final class DatabaseSession {
    private static SqlSessionFactory factory;
    private DatabaseSession() {}

    public static synchronized SqlSession open() throws IOException {
        if (factory == null) {
            var mysql = ApplicationConfig.child(ApplicationConfig.section("spring"), "datasource");
            var pool = ApplicationConfig.child(mysql, "druid");
            var dataSource = new DruidDataSource();
            dataSource.setDriverClassName(ApplicationConfig.requiredString(mysql, "spring.datasource", "driver-class-name"));
            dataSource.setUrl(ApplicationConfig.requiredString(mysql, "spring.datasource", "url"));
            dataSource.setUsername(ApplicationConfig.requiredString(mysql, "spring.datasource", "username"));
            dataSource.setPassword(ApplicationConfig.requiredString(mysql, "spring.datasource", "password"));
            dataSource.setInitialSize(ApplicationConfig.integer(pool, "initial-size", 5));
            dataSource.setMinIdle(ApplicationConfig.integer(pool, "min-idle", 10));
            dataSource.setMaxActive(ApplicationConfig.integer(pool, "max-active", 20));
            dataSource.setMaxWait(ApplicationConfig.integer(pool, "max-wait", 60_000));
            dataSource.setMinEvictableIdleTimeMillis(
                    ApplicationConfig.integer(pool, "min-evictable-idle-time-millis", 300_000));
            dataSource.setTimeBetweenEvictionRunsMillis(
                    ApplicationConfig.integer(pool, "time-between-eviction-runs-millis", 60_000));
            dataSource.setTestWhileIdle(true);
            dataSource.setConnectTimeout(10_000);
            dataSource.setSocketTimeout(60_000);
            Runtime.getRuntime().addShutdownHook(new Thread(dataSource::close, "mysql-pool-close"));
            var configuration = new MybatisConfiguration();
            configuration.setEnvironment(new Environment("cloud", new JdbcTransactionFactory(), dataSource));
            configuration.setMapUnderscoreToCamelCase(true);
            configuration.setLocalCacheScope(org.apache.ibatis.session.LocalCacheScope.STATEMENT);
            configuration.addMapper(PoolMapper.class);
            configuration.addMapper(PoolCatalogMapper.class);
            configuration.addMapper(FactoryScanProgressMapper.class);
            configuration.addMapper(GraphImportProgressMapper.class);
            configuration.addMapper(LiquidityMapper.class);
            configuration.addMapper(LiquidityScanProgressMapper.class);
            configuration.addMapper(LiveScanMapper.class);
            configuration.addMapper(LiquidityValuationMapper.class);
            configuration.addMapper(FactoryMonitorConfigMapper.class);
            factory = new MybatisSqlSessionFactoryBuilder().build(configuration);
        }
        // A session owns one JDBC connection. Services explicitly commit related writes together.
        return factory.openSession(false);
    }
}
