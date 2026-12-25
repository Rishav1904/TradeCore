package com.tradecore.model;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;

public record Trade(
    long id,
    String buyId,
    String sellId,
    String buyer,
    String seller,
    String symbol,
    BigDecimal price,
    long quantity,
    BigDecimal value,
    Instant time,
    long sequence)
    implements Serializable {}
