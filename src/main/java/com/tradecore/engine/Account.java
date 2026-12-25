package com.tradecore.engine;

import static com.tradecore.validation.Rules.*;

import com.tradecore.model.Holding;
import com.tradecore.model.Order;
import com.tradecore.model.User;
import com.tradecore.model.Wallet;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

final class Account implements Serializable {
  final User user;
  private BigDecimal cash = ZERO, reserved = ZERO;
  private final Map<String, Holding> positions = new TreeMap<>();

  Account(User user) {
    this.user = user;
  }

  Wallet wallet() {
    return new Wallet(cash, reserved);
  }

  Holding holding(String symbol) {
    return positions.getOrDefault(symbol, new Holding(0, 0));
  }

  Map<String, Holding> holdings() {
    return Collections.unmodifiableMap(new TreeMap<>(positions));
  }

  void move(BigDecimal amount, String symbol, long units) {
    cash = cash.add(amount);
    if (units != 0) {
      Holding h = holding(symbol);
      positions.put(symbol, new Holding(Math.addExact(h.quantity(), units), h.reserved()));
    }
    verify(symbol);
  }

  void reserve(Order o, long delta) {
    if (o.buy()) reserved = reserved.add(cost(o.price(), delta));
    else {
      Holding h = holding(o.symbol());
      positions.put(o.symbol(), new Holding(h.quantity(), Math.addExact(h.reserved(), delta)));
    }
    verify(o.symbol());
  }

  private void verify(String symbol) {
    var h = holding(symbol);
    if (h.available() < 0
        || h.reserved() < 0
        || reserved.signum() < 0
        || cash.compareTo(reserved) < 0)
      throw new IllegalStateException("Accounting invariant violated");
  }
}
