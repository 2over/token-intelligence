package com.cover.serviceImpl;

import com.cover.entity.PoolCatalog;
import org.web3j.abi.FunctionEncoder;
import org.web3j.abi.FunctionReturnDecoder;
import org.web3j.abi.TypeReference;
import org.web3j.abi.datatypes.*;
import org.web3j.crypto.Hash;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameterName;
import org.web3j.protocol.core.methods.request.Transaction;
import org.web3j.protocol.http.HttpService;
import org.web3j.utils.Numeric;

import java.io.IOException;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

/** Reads immutable V3 pool metadata in groups using a read-only BSC Multicall3 call. */
final class V3PoolMetadataReader implements AutoCloseable {
    private static final String MULTICALL3 = "0xca11bde05977b3631167028862be2a173976ca11";
    private static final int POOLS_PER_CALL = 100;
    private static final List<String> SELECTORS = List.of("factory()", "token0()", "token1()", "fee()")
            .stream().map(signature -> Hash.sha3String(signature).substring(0, 10)).toList();
    private final Web3j rpc;
    private final String dexName;

    V3PoolMetadataReader(String rpcUrl, String dexName) {
        rpc = Web3j.build(new HttpService(rpcUrl));
        this.dexName = dexName;
    }

    List<PoolCatalog> read(long chainId, String factory, List<PoolRef> refs) throws IOException, InterruptedException {
        List<PoolCatalog> pools = new ArrayList<>(refs.size());
        for (int first = 0; first < refs.size(); first += POOLS_PER_CALL) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            List<PoolRef> group = refs.subList(first, Math.min(first + POOLS_PER_CALL, refs.size()));
            List<PoolCatalog> decoded = null;
            for (int attempt = 1; ; attempt++) {
                try {
                    decoded = readGroup(chainId, factory, group);
                    break;
                } catch (IOException | org.web3j.protocol.exceptions.ClientConnectionException error) {
                    if (attempt >= 4) throw new IOException("池元数据 RPC 查询失败: " + error.getMessage(), error);
                    long delay = 2L << (attempt - 1);
                    System.err.printf("[%s][池元数据重试] 首个池=%s, 数量=%d, 等待%d秒: %s%n",
                            dexName, group.get(0).pool(), group.size(), delay, error.getMessage());
                    Thread.sleep(delay * 1000);
                }
            }
            pools.addAll(decoded);
        }
        return pools;
    }

    private List<PoolCatalog> readGroup(long chainId, String factory, List<PoolRef> refs) throws IOException {
        List<Call3> calls = new ArrayList<>(refs.size() * SELECTORS.size());
        for (PoolRef ref : refs) {
            for (String selector : SELECTORS) calls.add(new Call3(ref.pool(), selector));
        }
        Function function = new Function("aggregate3", List.of(new DynamicArray<>(Call3.class, calls)),
                List.of(new TypeReference<DynamicArray<CallResult>>() {}));
        String input = FunctionEncoder.encode(function);
        var response = rpc.ethCall(Transaction.createEthCallTransaction(null, MULTICALL3, input),
                DefaultBlockParameterName.LATEST).send();
        if (response.hasError() || response.getValue() == null || response.isReverted()) {
            throw new IOException("Multicall3 eth_call: " + (response.hasError() ? response.getError().getMessage() : "invalid response"));
        }
        List<Type> decoded = FunctionReturnDecoder.decode(response.getValue(), function.getOutputParameters());
        if (decoded.size() != 1 || !(decoded.get(0) instanceof DynamicArray<?> results)
                || results.getValue().size() != calls.size()) {
            throw new IOException("Invalid Multicall3 response length");
        }
        List<PoolCatalog> pools = new ArrayList<>(refs.size());
        for (int i = 0; i < refs.size(); i++) {
            PoolRef ref = refs.get(i);
            int offset = i * SELECTORS.size();
            String actualFactory = address(word(results, offset, ref.pool()));
            String token0 = address(word(results, offset + 1, ref.pool()));
            String token1 = address(word(results, offset + 2, ref.pool()));
            BigInteger fee = new BigInteger(1, word(results, offset + 3, ref.pool()));
            if (!factory.equals(actualFactory) || token0.compareTo(token1) >= 0 || fee.bitLength() > 24) {
                throw new IOException("Invalid V3 pool metadata or mismatched Factory: " + ref.pool());
            }
            pools.add(new PoolCatalog(null, chainId, factory, ref.pool(), token0, token1,
                    fee.intValueExact(), ref.createdBlock(), null, "THE_GRAPH", null, null));
        }
        return pools;
    }

    private static byte[] word(DynamicArray<?> results, int index, String pool) throws IOException {
        if (!(results.getValue().get(index) instanceof CallResult result)
                || !result.success.getValue() || result.data.getValue().length != 32) {
            throw new IOException("Multicall3 returned invalid pool value: " + pool);
        }
        return result.data.getValue();
    }

    private static String address(byte[] bytes) throws IOException {
        for (int i = 0; i < 12; i++) if (bytes[i] != 0) throw new IOException("Invalid ABI address");
        return Numeric.toHexString(java.util.Arrays.copyOfRange(bytes, 12, 32));
    }

    @Override public void close() { rpc.shutdown(); }

    record PoolRef(String pool, long createdBlock) {}

    public static final class Call3 extends DynamicStruct {
        public Call3(String pool, String selector) {
            super(new Address(pool), new Bool(true), new DynamicBytes(Numeric.hexStringToByteArray(selector)));
        }
    }

    public static final class CallResult extends DynamicStruct {
        final Bool success;
        final DynamicBytes data;
        public CallResult(Bool success, DynamicBytes data) {
            super(success, data);
            this.success = success;
            this.data = data;
        }
    }
}
