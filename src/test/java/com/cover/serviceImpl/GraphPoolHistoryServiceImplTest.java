package com.cover.serviceImpl;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class GraphPoolHistoryServiceImplTest {
    private static final String FACTORY = "0x0bfbcf9fa4f9c56b0f40a671ad40e0805a091865";
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void messariScalarPagePreservesPoolAddressesAndSnapshotBoundaries() throws Exception {
        var rows = json.readTree("""
                [{"id":"0x000019b3283ddd35cc91790f1ddd85e63d11c7fb","createdBlockNumber":"42731223"},
                 {"id":"0x00004aae5aff462ff6ca621624a43d8a212fbfca","createdBlockNumber":"38261994"}]
                """);
        var refs = GraphPoolHistoryServiceImpl.decodeMessariRefs(rows, "", 113799773);
        assertEquals(2, refs.size());
        assertEquals("0x000019b3283ddd35cc91790f1ddd85e63d11c7fb", refs.get(0).pool());
        assertEquals(42731223L, refs.get(0).createdBlock());
        assertThrows(IOException.class, () -> GraphPoolHistoryServiceImpl.decodeMessariRefs(rows, "", 40000000));
        assertThrows(IOException.class, () -> GraphPoolHistoryServiceImpl.decodeMessariRefs(rows, refs.get(0).pool(), 113799773));
    }

    @Test
    void existingUniswapSchemaStillUsesFeeTier() throws Exception {
        var service = new GraphPoolHistoryServiceImpl(56, FACTORY, "test", "https://example.com", 1000);
        var row = json.readTree("""
                {"id":"0x000019b3283ddd35cc91790f1ddd85e63d11c7fb",
                 "createdAtBlockNumber":"42731223","feeTier":"500",
                 "token0":{"id":"0x92ff2aad101569e1e2842792f03dc95a72d9c229"},
                 "token1":{"id":"0xbb4cdb9cbd36b01bd1cbaebf2de08d9173bc095c"}}
                """);
        assertEquals(500, service.decodePoolRow(row, 113799773).getFee());
    }
}
