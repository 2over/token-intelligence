package com.cover.serviceImpl;

import com.cover.entity.FactoryMonitorConfig;
import com.cover.entity.LiveScanProgress;
import com.cover.config.DatabaseSession;
import com.cover.mapper.FactoryMonitorConfigMapper;
import com.cover.mapper.LiveScanMapper;
import org.apache.ibatis.session.SqlSession;

import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.*;

/** Refreshes enabled factories without reopening the shared chain subscription. */
final class FactoryMonitorRegistry implements AutoCloseable {
    private static final long HISTORY_RETRY_MS = 60_000;
    private final long chainId;
    private final String selectedFactory;
    private final String rpcUrl;
    private final LiveScanStore scans = new LiveScanStore();
    private final PoolCatalogStore catalog = new PoolCatalogStore();
    private final ExecutorService importer = Executors.newSingleThreadExecutor();
    private final ExecutorService catalogLoader = Executors.newSingleThreadExecutor();
    // Only the scanning thread changes the registry; the WS callback reads this snapshot.
    private volatile Map<String, State> active = Map.of();
    private final Map<String, HistoryJob> jobs = new HashMap<>();
    private final Map<String, CatalogJob> catalogJobs = new HashMap<>();

    FactoryMonitorRegistry(long chainId, String rpcUrl, String selectedFactory) {
        this.chainId = chainId;
        this.rpcUrl = rpcUrl;
        this.selectedFactory = selectedFactory;
    }

    Collection<State> states() { return active.values(); }
    State get(String factory) { return active.get(factory); }

    void refresh(SqlSession db, long finalized) throws SQLException {
        List<FactoryMonitorConfig> configs = db.getMapper(FactoryMonitorConfigMapper.class).enabled(chainId);
        Map<String, State> next = new LinkedHashMap<>();
        Set<String> enabled = new HashSet<>();
        var progressMapper = db.getMapper(LiveScanMapper.class);
        for (var config : configs) {
            String factory = config.getFactory().toLowerCase(Locale.ROOT);
            if (selectedFactory != null && !selectedFactory.equals(factory)) continue;
            String name = config.getDexName() == null || config.getDexName().isBlank() ? factory : config.getDexName();
            if (!factory.matches("0x[0-9a-f]{40}") || config.getStartBlock() < -1) {
                System.err.printf("[%s][监听配置] 无效 Factory 或起始高度: %s%n", name, config.getFactory());
                continue;
            }
            enabled.add(factory);
            State state = active.get(factory);
            if (state != null) {
                state.name = name;
                next.put(factory, state);
                continue;
            }
            LiveScanProgress progress = progressMapper.find(chainId, factory);
            long start = config.getStartBlock() == -1 ? finalized + 1 : config.getStartBlock();
            if (progress == null && start == 0) {
                Long finishedAt = historyStart(config, factory, progressMapper);
                if (finishedAt == null) continue;
                start = finishedAt;
            }
            HistoryJob job = jobs.remove(factory);
            if (job != null && !job.future.isDone()) job.future.cancel(true);
            if (progress == null) {
                progress = scans.getOrCreate(db, chainId, factory, start);
            }
            Map<String, Long> known = loadCatalog(factory, name, progress.getNextBlock());
            if (known == null) continue;
            state = new State(factory, name, progress, known);
            next.put(factory, state);
            System.out.printf("[%s][监听启用] factory=%s, 监控池数量=%d, next=%d%n",
                    state.name, factory, state.known.size(), progress.getNextBlock());
        }
        // End the read transaction so the next refresh sees external configuration changes.
        db.commit(true);
        for (String factory : active.keySet()) {
            if (!next.containsKey(factory)) System.out.printf("[%s][监听停用] factory=%s%n", active.get(factory).name, factory);
        }
        active = Collections.unmodifiableMap(next);
        jobs.entrySet().removeIf(entry -> {
            if (enabled.contains(entry.getKey())) return false;
            entry.getValue().future.cancel(true);
            return true;
        });
        catalogJobs.entrySet().removeIf(entry -> {
            if (enabled.contains(entry.getKey())) return false;
            entry.getValue().future.cancel(true);
            return true;
        });
    }

    private Map<String, Long> loadCatalog(String factory, String name, long nextBlock) {
        CatalogJob job = catalogJobs.get(factory);
        // If another scanner advanced this Factory while the catalog was being loaded,
        // discard the old snapshot; the new catalog must cover at least its current cursor.
        if (job != null && job.nextBlock != nextBlock) {
            job.future.cancel(true);
            catalogJobs.remove(factory);
            System.err.printf("[%s][池目录加载] 扫描断点已变化，重新加载池目录%n", name);
            job = null;
        }
        if (job == null) {
            System.out.printf("[%s][池目录加载] 后台任务已提交，断点=%d%n", name, nextBlock);
            Future<Map<String, Long>> future = catalogLoader.submit(() -> {
                try (var session = DatabaseSession.open()) {
                    System.out.printf("[%s][池目录加载] 开始分页加载%n", name);
                    Map<String, Long> pools = catalog.loadPoolHeights(session, chainId, factory, name);
                    session.commit(true);
                    return pools;
                }
            });
            catalogJobs.put(factory, new CatalogJob(nextBlock, future));
            return null;
        }
        if (!job.future.isDone()) return null;
        catalogJobs.remove(factory);
        try {
            return job.future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | CancellationException e) {
            System.err.printf("[%s][池目录加载] 失败，下次配置刷新时重试: %s%n", name, e.getMessage());
        }
        return null;
    }

    private Long historyStart(FactoryMonitorConfig config, String factory, LiveScanMapper progressMapper) {
        String source = config.getHistorySource().toUpperCase(Locale.ROOT);
        String subgraph = config.getGraphSubgraphId();
        Long historicalStart = config.getHistoryStartBlock();
        boolean sqd = "SQD".equals(source);
        if (!sqd && !"GRAPH".equals(source) && !"MESSARI".equals(source)) {
            System.err.printf("[%s][等待历史池] 无效 history_source=%s%n", config.getDexName(), source);
            return null;
        }
        if (!sqd) {
            Long snapshot = progressMapper.completedSnapshot(chainId, factory, subgraph);
            if (snapshot != null) return snapshot + 1;
        }
        String signature = source + ":" + subgraph + ":" + historicalStart;
        HistoryJob previous = jobs.get(factory);
        if (previous != null && !previous.signature.equals(signature)) {
            previous.future.cancel(true);
            jobs.remove(factory);
            previous = null;
        }
        if (sqd ? historicalStart == null || historicalStart < 0
                : subgraph == null || !subgraph.matches("[A-Za-z0-9]+")) {
            System.err.printf("[%s][等待历史池] 缺少有效历史源配置%n", config.getDexName());
            return null;
        }
        long now = System.currentTimeMillis();
        if (previous != null) {
            if (!previous.future.isDone()) return null;
            try {
                Long next = previous.future.get();
                if (next != null) return next;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            } catch (ExecutionException | CancellationException e) {
                System.err.printf("[%s][历史池导入] %s%n", config.getDexName(), e.getMessage());
            }
            if (now - previous.started < HISTORY_RETRY_MS) return null;
        }
        String name = config.getDexName();
        System.out.printf("[%s][历史池导入] %s 后台导入，其他 Factory 继续监听%n", name, source);
        Future<Long> future = importer.submit(() -> {
            try {
                return ConfiguredPoolHistoryServiceImpl.replay(config, rpcUrl);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (Exception error) {
                System.err.printf("[%s][历史池导入] 失败，稍后重试: %s%n", name, error.getMessage());
            }
            return null;
        });
        jobs.put(factory, new HistoryJob(signature, future, now));
        return null;
    }

    @Override public void close() {
        importer.shutdownNow();
        catalogLoader.shutdownNow();
    }

    static final class State {
        final String factory;
        volatile String name;
        LiveScanProgress progress;
        final Map<String, Long> known;

        State(String factory, String name, LiveScanProgress progress, Map<String, Long> known) {
            this.factory = factory;
            this.name = name;
            this.progress = progress;
            this.known = known;
        }
    }

    private record HistoryJob(String signature, Future<Long> future, long started) {}
    private record CatalogJob(long nextBlock, Future<Map<String, Long>> future) {}
}
