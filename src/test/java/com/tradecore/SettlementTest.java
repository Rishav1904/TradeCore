package com.tradecore;

import static com.tradecore.model.TimeInForce.*;
import static com.tradecore.validation.Rules.*;
import static org.junit.jupiter.api.Assertions.*;

import com.tradecore.engine.Command;
import com.tradecore.engine.Exchange;
import com.tradecore.model.Holding;
import com.tradecore.model.MarketData;
import com.tradecore.model.Wallet;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SettlementTest {
  Exchange x = new Exchange();

  Object run(String s) {
    var r = x.apply(Command.parse(s), Instant.EPOCH);
    assertTrue(r.ok(), r.message());
    return r.data();
  }

  @BeforeEach
  void seed() {
    run("create_user a Rishav");
    run("create_user b Rahul");
    run("deposit a 100");
    run("allocate b tcs 10");
  }

  @Test
  void improvedPrice() {
    run("sell b tcs 8 5");
    run("buy a tcs 10 8");
    assertEquals(new Wallet(money("60"), money("30")), run("balance a"));
    assertEquals(new Holding(5, 0), ((Map<?, ?>) run("holdings a")).get("TCS"));
    run("cancel a ORD002");
    assertEquals(new Wallet(money("60"), ZERO), run("balance a"));
  }

  @Test
  void fokRollback() {
    run("sell b tcs 10 5");
    run("market_buy a tcs 5 49 FOK");
    assertEquals(List.of(), run("trades tcs"));
    assertEquals(5, ((MarketData) run("quote tcs")).sells());
  }

  @Test
  void invalidModification() {
    run("buy a tcs 10 10");
    Object before = run("order ORD001");
    assertFalse(x.apply(Command.parse("modify a ORD001 11 10"), Instant.EPOCH).ok());
    assertEquals(before, run("order ORD001"));
  }
}
