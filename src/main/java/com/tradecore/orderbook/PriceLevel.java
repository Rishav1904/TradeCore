package com.tradecore.orderbook;

import static com.tradecore.validation.Rules.*;

import com.tradecore.model.Order;
import java.io.Serializable;
import java.util.Collection;
import java.util.LinkedHashMap;

public final class PriceLevel implements Serializable {
  private final LinkedHashMap<String, Order> fifo = new LinkedHashMap<>();
  private long quantity;

  public long quantity() {
    return quantity;
  }

  Collection<Order> orders() {
    return fifo.values();
  }

  void replace(Order old, Order next) {
    if (old != null) quantity -= old.remaining();
    if (next == null) fifo.remove(old.id());
    else {
      quantity = Math.addExact(quantity, next.remaining());
      fifo.put(next.id(), next);
    }
  }
}
