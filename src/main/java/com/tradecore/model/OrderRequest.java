package com.tradecore.model;

import java.io.Serializable;
import java.math.BigDecimal;

public record OrderRequest(
    String user,
    String symbol,
    OrderSide side,
    OrderType type,
    BigDecimal price,
    long quantity,
    TimeInForce tif,
    BigDecimal cap)
    implements Serializable {}
