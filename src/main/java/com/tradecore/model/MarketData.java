package com.tradecore.model;

import java.io.Serializable;
import java.math.BigDecimal;
import java.math.BigInteger;

public record MarketData(
    BigDecimal bid,
    BigDecimal ask,
    BigDecimal spread,
    BigDecimal last,
    BigInteger volume,
    long buys,
    long sells)
    implements Serializable {}
