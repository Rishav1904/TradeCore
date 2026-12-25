package com.tradecore.orderbook;

import static com.tradecore.model.OrderType.*;
import static com.tradecore.model.TimeInForce.*;
import static com.tradecore.validation.Rules.*;

import com.tradecore.model.MarketData;
import com.tradecore.model.Order;
import com.tradecore.model.Trade;
import java.io.Serializable;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public final class OrderBook implements Serializable {
  private final TreeMap<BigDecimal, PriceLevel> bids = new TreeMap<>(Comparator.reverseOrder()),
      asks = new TreeMap<>();
  private BigDecimal last;
  private BigInteger volume = BigInteger.ZERO;
  private long buys, sells;

  private TreeMap<BigDecimal, PriceLevel> side(boolean buy) {
    return buy ? bids : asks;
  }

  public long total(boolean buy) {
    return buy ? buys : sells;
  }

  public MarketData quote() {
    BigDecimal b = bids.isEmpty() ? null : bids.firstKey(),
        a = asks.isEmpty() ? null : asks.firstKey();
    return new MarketData(
        b, a, b == null || a == null ? null : a.subtract(b), last, volume, buys, sells);
  }

  public Map<BigDecimal, Long> depth(boolean buy, int n) {
    var rows = new LinkedHashMap<BigDecimal, Long>();
    for (var e : side(buy).entrySet()) {
      if (rows.size() == n) break;
      rows.put(e.getKey(), e.getValue().quantity());
    }
    return Collections.unmodifiableMap(rows);
  }

  public void record(Trade t) {
    last = t.price();
    volume = volume.add(BigInteger.valueOf(t.quantity()));
  }

  // Same level replacement retains the existing LinkedHashMap position.
  public void replace(Order old, Order next) {
    Order key = old != null ? old : next;
    var map = side(key.buy());
    long delta = (next == null ? 0 : next.remaining()) - (old == null ? 0 : old.remaining());
    if (key.buy()) buys = Math.addExact(buys, delta);
    else sells = Math.addExact(sells, delta);
    var level = map.computeIfAbsent(key.price(), p -> new PriceLevel());
    level.replace(old, next);
    if (level.quantity() == 0) map.remove(key.price());
  }

  public record Fill(Order maker, long quantity) {}

  public record Plan(List<Fill> fills, long left, boolean self) {}

  // Walk once without modifying the book. FOK can discard this entire plan.
  public Plan plan(Order incoming, BigDecimal budget) {
    var fills = new ArrayList<Fill>();
    long left = incoming.remaining();
    for (var e : side(!incoming.buy()).entrySet()) {
      BigDecimal p = e.getKey();
      if (incoming.type() == LIMIT
          && (incoming.buy()
              ? p.compareTo(incoming.price()) > 0
              : p.compareTo(incoming.price()) < 0)) break;
      for (Order maker : e.getValue().orders()) {
        if (maker.user().equals(incoming.user())) return new Plan(List.copyOf(fills), left, true);
        long q = Math.min(left, maker.remaining());
        if (budget != null) {
          q = budget.divideToIntegralValue(p).min(BigDecimal.valueOf(q)).longValueExact();
          if (q == 0) return new Plan(List.copyOf(fills), left, false);
          budget = budget.subtract(cost(p, q));
        }
        fills.add(new Fill(maker, q));
        left -= q;
        if (left == 0 || q < maker.remaining()) return new Plan(List.copyOf(fills), left, false);
      }
    }
    return new Plan(List.copyOf(fills), left, false);
  }
}
