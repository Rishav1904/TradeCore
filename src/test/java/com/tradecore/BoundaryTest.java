package com.tradecore;

import static com.tradecore.validation.Rules.*;
import static org.junit.jupiter.api.Assertions.*;

import com.tradecore.concurrency.Engine;
import com.tradecore.engine.Exchange;
import com.tradecore.model.*;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class BoundaryTest {
  @Test
  void oversizedBidBookDoesNotDamageFirstOrder() {
    try (var e = Engine.memory()) {
      e.run("CREATE_USER A A");
      e.run("DEPOSIT A 999999999999999999");
      assertTrue(e.run("BUY A TCS 0.01 " + Long.MAX_VALUE).ok());
      var balance = e.run("balance A").data();
      assertFalse(e.run("BUY A TCS 0.01 1").ok());
      assertEquals(balance, e.run("balance A").data());
      assertEquals(Long.MAX_VALUE, ((MarketData) e.run("quote TCS").data()).buys());
      assertTrue(e.run("cancel A ORD001").ok());
      assertEquals(ZERO, ((Wallet) e.run("balance A").data()).reserved());
    }
  }

  @Test
  void snapshotIsDetached() {
    try (var e = Engine.memory()) {
      e.run("CREATE_USER A A");
      e.run("DEPOSIT A 100");
      e.run("BUY A TCS 2 2");
      e.run("BUY A TCS 3 1");
      var depth = (Exchange.Depth) e.run("DEPTH TCS 1").data();
      assertEquals(List.of(money("3")), List.copyOf(depth.bids().keySet()));
      assertThrows(
          UnsupportedOperationException.class, () -> depth.bids().put(BigDecimal.ONE, 10L));
      e.run("cancel A ORD002");
      assertEquals(1L, depth.bids().get(money("3")).longValue());
    }
  }

  @Test
  void selfCrossingAmendmentCannotConsumeThirdPartyShares() {
    try (var e = Engine.memory()) {
      for (String line :
          List.of(
              "CREATE_USER A A",
              "CREATE_USER B B",
              "deposit A 100",
              "allocate A TCS 10",
              "allocate B TCS 10",
              "buy A TCS 5 2",
              "sell B TCS 6 1",
              "sell A TCS 7 1")) assertTrue(e.run(line).ok());
      var before = e.run("book TCS").data();
      assertFalse(e.run("modify A ORD001 7 2").ok());
      assertEquals(before, e.run("book TCS").data());
      assertEquals(List.of(), e.run("trades TCS").data());
    }
  }

  @Test
  void amendmentCannotOverflowEffectiveQuantity() {
    try (var e = Engine.memory()) {
      for (String line :
          List.of(
              "CREATE_USER A A",
              "CREATE_USER B B",
              "deposit A 100",
              "allocate B TCS 10",
              "buy A TCS 5 2",
              "sell B TCS 5 1")) assertTrue(e.run(line).ok());
      var before = e.run("order ORD001").data();
      assertFalse(e.run("modify A ORD001 5 " + Long.MAX_VALUE).ok());
      assertEquals(before, e.run("order ORD001").data());
    }
  }

  @Test
  void dayPartialExpiresOnlyRemaining() {
    try (var e = Engine.memory()) {
      for (String line :
          List.of(
              "CREATE_USER A A",
              "CREATE_USER B B",
              "deposit A 100",
              "allocate B TCS 10",
              "sell B TCS 5 10 DAY",
              "buy A TCS 5 4",
              "close_market")) assertTrue(e.run(line).ok());
      Order o = (Order) e.run("order ORD001").data();
      assertEquals(OrderStatus.EXPIRED, o.status());
      assertEquals(4, o.executed());
      assertEquals(6, o.remaining());
      assertEquals(
          new Holding(6, 0), ((java.util.Map<?, ?>) e.run("holdings B").data()).get("TCS"));
    }
  }
}
