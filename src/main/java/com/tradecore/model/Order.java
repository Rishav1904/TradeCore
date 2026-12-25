package com.tradecore.model;

import static com.tradecore.model.OrderStatus.*;

import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

public record Order(
    String id,
    String user,
    String symbol,
    OrderSide side,
    OrderType type,
    TimeInForce tif,
    BigDecimal price,
    long original,
    long remaining,
    long executed,
    BigDecimal turnover,
    OrderStatus status,
    Instant created,
    Instant updated,
    long sequence,
    long priority)
    implements Serializable {
  public static Order create(String id, OrderRequest r, long seq, Instant time) {
    return new Order(
        id,
        r.user(),
        r.symbol(),
        r.side(),
        r.type(),
        r.tif(),
        r.price(),
        r.quantity(),
        r.quantity(),
        0,
        BigDecimal.ZERO,
        NEW,
        time,
        time,
        seq,
        seq);
  }

  public boolean buy() {
    return side == OrderSide.BUY;
  }

  public boolean active() {
    return status == OPEN || status == PARTIALLY_FILLED;
  }

  public BigDecimal average() {
    return executed == 0
        ? null
        : turnover.divide(BigDecimal.valueOf(executed), 2, RoundingMode.HALF_UP);
  }

  public Order amend(BigDecimal p, long q, long seq, Instant now) {
    if (!active() || q <= 0 || p.signum() <= 0) throw new IllegalStateException();
    Math.addExact(executed, q);
    long rank = p.compareTo(price) == 0 && q <= remaining ? priority : seq;
    return new Order(
        id, user, symbol, side, type, tif, p, original, q, executed, turnover, NEW, created, now,
        sequence, rank);
  }

  public Order fill(long q, BigDecimal value, Instant now) {
    if (q <= 0 || q > remaining || value.signum() <= 0) throw new IllegalStateException();
    return copy(
        remaining - q,
        Math.addExact(executed, q),
        turnover.add(value),
        q == remaining ? FILLED : PARTIALLY_FILLED,
        now);
  }

  public Order finish(OrderStatus next, Instant now) {
    if (next != CANCELLED
        && next != EXPIRED
        && next != REJECTED
        && next != OPEN
        && next != PARTIALLY_FILLED) throw new IllegalStateException();
    if (next == OPEN && executed != 0
        || next == PARTIALLY_FILLED && executed == 0
        || next == REJECTED && executed != 0
        || next == EXPIRED && tif != TimeInForce.DAY) throw new IllegalStateException();
    return copy(remaining, executed, turnover, next, now);
  }

  private Order copy(long q, long done, BigDecimal value, OrderStatus next, Instant now) {
    if (status != NEW && !active()) throw new IllegalStateException("Terminal order");
    return new Order(
        id, user, symbol, side, type, tif, price, original, q, done, value, next, created, now,
        sequence, priority);
  }
}
