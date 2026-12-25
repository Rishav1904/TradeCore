package com.tradecore.model;

import java.io.Serializable;

public record EngineStatistics(
    long sequence,
    int users,
    int orders,
    int active,
    int trades,
    int ledgerEntries,
    boolean marketOpen)
    implements Serializable {}
