package com.tradecore.model;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;

public record Transaction(
    long sequence,
    Instant time,
    String user,
    String kind,
    long tradeId,
    BigDecimal cash,
    String symbol,
    long shares)
    implements Serializable {}
