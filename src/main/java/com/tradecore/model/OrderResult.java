package com.tradecore.model;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;

public record OrderResult(Order order, List<Trade> trades, BigDecimal reserved, long reservedShares)
    implements Serializable {
  public OrderResult {
    trades = List.copyOf(trades);
  }
}
