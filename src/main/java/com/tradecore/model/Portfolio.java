package com.tradecore.model;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;

public record Portfolio(BigDecimal cash, BigDecimal markedShares, List<String> unpriced)
    implements Serializable {
  public Portfolio {
    unpriced = List.copyOf(unpriced);
  }
}
