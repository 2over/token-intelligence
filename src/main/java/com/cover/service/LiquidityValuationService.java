package com.cover.service;

public interface LiquidityValuationService extends AutoCloseable {
    void start();
    @Override void close();
}
