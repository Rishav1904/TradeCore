package com.tradecore.validation;

import java.math.BigDecimal;

public final class Rules {
  private Rules() {}

  public static final BigDecimal ZERO = new BigDecimal("0.00");

  public static class Rejection extends IllegalArgumentException {
    public Rejection(String reason) {
      super(reason);
    }
  }

  public static void check(boolean valid, String reason) {
    if (!valid) throw new Rejection(reason);
  }

  public static BigDecimal money(String s) {
    check(
        s.matches("[0-9]{1,18}(\\.[0-9]{1,2})?"),
        "Use positive INR, maximum 18 digits and 2 decimals (tick 0.01)");
    var p = new BigDecimal(s).setScale(2);
    check(p.signum() > 0, "Amount must be positive");
    return p;
  }

  public static long quantity(String s) {
    try {
      long n = Long.parseLong(s);
      check(n > 0, "Quantity must be positive");
      return n;
    } catch (NumberFormatException e) {
      throw new Rejection("Expected positive 64-bit integer");
    }
  }

  public static BigDecimal cost(BigDecimal price, long q) {
    return price.multiply(BigDecimal.valueOf(q));
  }
}
