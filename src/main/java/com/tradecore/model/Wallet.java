package com.tradecore.model;

import java.io.Serializable;
import java.math.BigDecimal;

public record Wallet(BigDecimal balance, BigDecimal reserved) implements Serializable {
  public BigDecimal available() {
    return balance.subtract(reserved);
  }
}
