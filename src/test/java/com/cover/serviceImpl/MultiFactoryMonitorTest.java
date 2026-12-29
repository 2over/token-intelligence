package com.cover.serviceImpl;

import org.junit.jupiter.api.Test;
import org.web3j.protocol.core.methods.response.Log;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MultiFactoryMonitorTest {
    private static final String UNI = "0xdb1d10011ad0ff90774d0c6bb92e5c5c8b4461f7";
    private static final String PANCAKE = "0x0bfbcf9fa4f9c56b0f40a671ad40e0805a091865";
    private static final String UNI_POOL = "0x" + "11".repeat(20);
    private static final String PANCAKE_POOL = "0x" + "22".repeat(20);
    private static final String SUSHI = "0x126555dd55a39328f69400d6ae4f782bd4c34abb";
    private static final String SUSHI_POOL = "0x" + "44".repeat(20);
    private static final String OTHER_POOL = "0x" + "33".repeat(20);

    @Test
    void sharedLogsAreRoutedByFactoryAndIndependentCursor() throws Exception {
        var monitor = new WebSocketMonitorServiceImpl(56, "wss://example.com", "https://example.com",
                25, 250, 5000, 4);
        // Factory logs and liquidity events are ordered by block and log index by the reader.
        List<Log> logs = List.of(created(UNI, UNI_POOL, 100, 1), mint(UNI_POOL, 100, 2),
                created(PANCAKE, PANCAKE_POOL, 101, 1), mint(PANCAKE_POOL, 101, 2),
                mint(OTHER_POOL, 101, 3), mint(UNI_POOL, 102, 1), mint(PANCAKE_POOL, 102, 2),
                created(SUSHI, SUSHI_POOL, 102, 3), mint(SUSHI_POOL, 102, 4),
                log(SUSHI_POOL, 103, 1, List.of(EventDecoder.BURN_TOPIC,
                        "0x" + word(1), "0x" + word(0), "0x" + word(10)),
                        "0x" + word(100) + word(200) + word(300)));
        var uni = monitor.decodeBatch(logs, UNI, Map.of(), 100);
        var pancake = monitor.decodeBatch(logs, PANCAKE, Map.of(), 101);
        var sushi = monitor.decodeBatch(logs, SUSHI, Map.of(), 102);
        assertEquals(1, sushi.pools().size());
        assertEquals(SUSHI, sushi.pools().get(0).getFactory());
        assertEquals(SUSHI_POOL, sushi.pools().get(0).getPool());
        assertEquals(List.of("MINT", "BURN"), sushi.events().stream().map(e -> e.getEventType()).toList());
        assertTrue(sushi.events().stream().allMatch(event -> SUSHI_POOL.equals(event.getPool())));
        var sushiResumed = monitor.decodeBatch(logs, SUSHI, Map.of(SUSHI_POOL, 102L), 103);
        assertTrue(sushiResumed.pools().isEmpty());
        assertEquals(1, sushiResumed.events().size());
        assertEquals("BURN", sushiResumed.events().get(0).getEventType());
        assertEquals(UNI, uni.pools().get(0).getFactory());
        assertEquals(PANCAKE, pancake.pools().get(0).getFactory());
        assertEquals(2, uni.events().size());
        assertEquals(2, pancake.events().size());
        assertTrue(uni.events().stream().allMatch(event -> UNI_POOL.equals(event.getPool())));
        assertTrue(pancake.events().stream().allMatch(event -> PANCAKE_POOL.equals(event.getPool())));

        // A restarted Factory must not process logs preceding its own persisted cursor.
        var resumed = monitor.decodeBatch(logs, PANCAKE, Map.of(PANCAKE_POOL, 101L), 102);
        assertTrue(resumed.pools().isEmpty());
        assertEquals(1, resumed.events().size());
        assertEquals(102, resumed.events().get(0).getBlockNumber());
    }

    private static Log created(String factory, String pool, long block, long index) {
        return log(factory, block, index, List.of(EventDecoder.POOL_CREATED_TOPIC,
                "0x" + word(1), "0x" + word(2), "0x" + word(500)),
                "0x" + word(10) + "0".repeat(24) + pool.substring(2));
    }

    private static Log mint(String pool, long block, long index) {
        return log(pool, block, index, List.of(EventDecoder.MINT_TOPIC,
                "0x" + word(1), "0x" + word(0), "0x" + word(10)),
                "0x" + word(1) + word(100) + word(200) + word(300));
    }

    private static String word(long value) { return String.format("%064x", value); }

    private static Log log(String address, long block, long index, List<String> topics, String data) {
        Log log = new Log();
        log.setAddress(address);
        log.setBlockNumber("0x" + Long.toHexString(block));
        log.setBlockHash("0x" + word(block));
        log.setTransactionHash("0x" + word(block * 100 + index));
        log.setLogIndex("0x" + Long.toHexString(index));
        log.setTopics(topics);
        log.setData(data);
        return log;
    }
}
