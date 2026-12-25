package com.tradecore;

import static com.tradecore.model.OrderStatus.*;
import static com.tradecore.model.TimeInForce.*;
import static com.tradecore.validation.Rules.*;
import static org.junit.jupiter.api.Assertions.*;

import com.tradecore.engine.Command;
import com.tradecore.engine.Exchange;
import com.tradecore.engine.Reply;
import com.tradecore.model.Holding;
import com.tradecore.model.MarketData;
import com.tradecore.model.Order;
import com.tradecore.model.OrderResult;
import com.tradecore.model.Portfolio;
import com.tradecore.model.Transaction;
import com.tradecore.model.Wallet;
import java.math.BigInteger;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TradingTest {
  final Exchange x = new Exchange();

  Object ok(String line) {
    Reply r = x.apply(Command.parse(line), Instant.EPOCH);
    assertTrue(r.ok(), line + " " + r.message());
    return r.data();
  }

  void reject(String line) {
    assertFalse(x.apply(Command.parse(line), Instant.EPOCH).ok(), line);
  }

  Order order(int n) {
    return (Order) ok("order ORD00" + n);
  }

  OrderResult submit(String cmd) {
    return (OrderResult) ok(cmd);
  }

  MarketData quote() {
    return (MarketData) ok("quote TCS");
  }

  Wallet wallet() {
    return (Wallet) ok("balance A");
  }

  @org.junit.jupiter.api.BeforeEach
  void setup() {
    for (String u : List.of("A", "B", "C")) {
      ok("create_user " + u + " name");
      ok("deposit " + u + " 1000");
      ok("allocate " + u + " tcs 50");
    }
  }

  @Test
  void exact() {
    ok("buy a tcs 10 4");
    var s = submit("sell b tcs 10 4");
    assertEquals(FILLED, s.order().status());
    assertEquals(FILLED, order(1).status());
    assertNull(quote().bid());
  }

  @Test
  void partial() {
    ok("buy a tcs 10 10");
    ok("sell b tcs 9 2");
    assertEquals(PARTIALLY_FILLED, order(1).status());
    assertEquals(8, quote().buys());
    assertEquals(money("80"), wallet().reserved());
  }

  @Test
  void bestBid() {
    ok("buy a tcs 10 10");
    ok("buy b tcs 11 20");
    var f = submit("sell c tcs 10.50 15");
    assertEquals(money("11"), f.order().average());
    assertEquals(5, order(2).remaining());
    assertEquals(10, order(1).remaining());
  }

  @Test
  void sweep() {
    ok("sell a tcs 12 2");
    ok("sell b tcs 10 3");
    var r = submit("market_buy c tcs 5 54");
    assertEquals("B", r.trades().getFirst().seller());
    assertEquals(2, r.trades().size());
    assertEquals(money("10.80"), r.order().average());
    assertEquals(BigInteger.valueOf(5), quote().volume());
  }

  @Test
  void fifoAfterFill() {
    ok("buy a tcs 5 4");
    ok("buy b tcs 5 4");
    ok("market_sell c tcs 2");
    ok("market_sell c tcs 3");
    assertEquals(FILLED, order(1).status());
    assertEquals(3, order(2).remaining());
  }

  @Test
  void empty() {
    assertEquals(CANCELLED, submit("market_sell a tcs 1").order().status());
    assertNull(quote().ask());
    assertNull(quote().spread());
  }

  @Test
  void spread() {
    ok("buy a tcs 10 1");
    ok("sell b tcs 11 1");
    assertEquals(money("1"), quote().spread());
  }

  @Test
  void self() {
    ok("sell a tcs 10 4");
    assertEquals(CANCELLED, submit("buy a tcs 11 5").order().status());
    assertEquals(4, quote().sells());
    assertNull(quote().bid());
  }

  @Test
  void selfAfterPartial() {
    ok("sell b tcs 9 1");
    ok("sell a tcs 10 1");
    var f = submit("buy a tcs 11 5");
    assertEquals(1, f.trades().size());
    assertEquals(CANCELLED, f.order().status());
    assertEquals(ZERO, wallet().reserved());
  }

  @Test
  void independent() {
    ok("buy a infy 10 5");
    ok("sell b tcs 9 5");
    assertNull(quote().bid());
    assertEquals(5, ((MarketData) ok("quote infy")).buys());
  }

  @Test
  void cancel() {
    ok("sell a tcs 5 10");
    ok("cancel a ORD001");
    assertEquals(0, quote().sells());
    assertEquals(new Holding(50, 0), ((Map<?, ?>) ok("holdings a")).get("TCS"));
    reject("cancel a ORD001");
  }

  @Test
  void filledCancel() {
    ok("buy a tcs 10 1");
    ok("sell b tcs 9 1");
    reject("cancel a ORD001");
    reject("modify a ORD001 11 2");
  }

  @Test
  void owner() {
    ok("buy a tcs 10 1");
    reject("modify b ORD001 9 1");
    reject("cancel b ORD001");
    assertEquals(money("10"), wallet().reserved());
  }

  @Test
  void amendPriceCross() {
    ok("buy a tcs 8 5");
    ok("sell b tcs 9 3");
    ok("modify a ORD001 10 5");
    assertEquals(money("20"), wallet().reserved());
    assertEquals(money("973"), wallet().balance());
  }

  @Test
  void increase() {
    ok("buy a tcs 10 5");
    ok("buy b tcs 10 5");
    ok("modify a ORD001 10 6");
    ok("market_sell c tcs 2");
    assertEquals(3, order(2).remaining());
  }

  @Test
  void reduce() {
    ok("buy a tcs 10 5");
    ok("buy b tcs 10 5");
    ok("market_sell c tcs 1");
    ok("modify a ORD001 10 2");
    ok("market_sell c tcs 2");
    assertEquals(3, order(1).executed());
    assertEquals(5, order(1).original());
    assertEquals(FILLED, order(1).status());
  }

  @Test
  void ioc() {
    ok("sell a tcs 10 1");
    var r = submit("buy b tcs 10 2 IOC");
    assertEquals(1, r.order().executed());
    assertEquals(CANCELLED, r.order().status());
    assertEquals(ZERO, r.reserved());
  }

  @Test
  void fok() {
    ok("buy a tcs 9 1");
    ok("buy b tcs 8 2");
    assertEquals(FILLED, submit("sell c tcs 8 3 FOK").order().status());
  }

  @Test
  void shortFok() {
    ok("buy a tcs 9 1");
    ok("buy b tcs 7 2");
    assertEquals(CANCELLED, submit("sell c tcs 8 2 FOK").order().status());
    assertEquals(3, quote().buys());
    assertNull(quote().last());
  }

  @Test
  void expiry() {
    ok("buy a tcs 10 2 DAY");
    ok("sell b tcs 11 3 DAY");
    ok("buy c tcs 9 1");
    ok("close_market");
    assertEquals(EXPIRED, order(1).status());
    assertEquals(EXPIRED, order(2).status());
    assertEquals(ZERO, wallet().reserved());
    assertEquals(1, quote().buys());
    reject("buy a tcs 10 1");
    ok("open_market");
    ok("buy a tcs 10 1");
  }

  @Test
  void funds() {
    ok("buy a tcs 10 100");
    reject("withdraw a 1");
    reject("buy a infy 1 1");
    assertEquals(ZERO, wallet().available());
    assertEquals(REJECTED, order(2).status());
  }

  @Test
  void budget() {
    ok("sell b tcs 3 10");
    var r = submit("market_buy a tcs 10 8.99");
    assertEquals(2, r.order().executed());
    assertEquals(money("994"), wallet().balance());
  }

  @Test
  void availableCap() {
    ok("buy a infy 999 1");
    ok("sell b tcs 1 10");
    assertEquals(1, submit("market_buy a tcs 10 100").order().executed());
    assertEquals(ZERO, wallet().available());
  }

  @Test
  void ledger() {
    ok("buy a tcs 10 10");
    ok("sell b tcs 10 10");
    var a = (Transaction) ((List<?>) ok("ledger a")).getLast();
    var b = (Transaction) ((List<?>) ok("ledger b")).getLast();
    assertEquals(a.tradeId(), b.tradeId());
    assertEquals(ZERO, a.cash().add(b.cash()));
    assertEquals(0, a.shares() + b.shares());
    assertEquals(money("900"), wallet().balance());
  }

  @Test
  void portfolio() {
    ok("sell b tcs 10 1");
    ok("buy a tcs 10 1");
    assertEquals(new Portfolio(money("990"), money("510"), List.of()), ok("portfolio a"));
  }

  @Test
  void overflow() {
    reject("allocate a tcs " + Long.MAX_VALUE);
    assertEquals(new Holding(50, 0), ((Map<?, ?>) ok("holdings a")).get("TCS"));
  }

  @Test
  void symbol() {
    ok("register_symbol ITC");
    ok("buy a ITC 1 2");
    assertEquals(2, ((MarketData) ok("quote ITC")).buys());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "sell a tcs 1 51",
        "buy a unknown 1 1",
        "buy z tcs 1 1",
        "create_user a duplicate",
        "withdraw b 1001",
        "buy a tcs 1 2 bad",
        "market_buy b tcs 1 1 GTC",
        "cancel a ORD999",
        "buy a tcs -1 1",
        "buy a tcs 10 0",
        "sell b tcs 0.001 2",
        "register_symbol TCS",
        "depth TCS 0",
        "modify a ORD001 1 2"
      })
  void rejects(String cmd) {
    reject(cmd);
    assertEquals(money("1000"), wallet().available());
    assertNull(quote().last());
  }
}
