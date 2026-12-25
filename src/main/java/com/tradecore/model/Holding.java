package com.tradecore.model;

import java.io.Serializable;

public record Holding(long quantity, long reserved) implements Serializable {
  public long available() {
    return quantity - reserved;
  }
}
