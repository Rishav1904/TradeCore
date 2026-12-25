package com.tradecore;

import static com.tradecore.model.OrderStatus.*;
import static com.tradecore.model.OrderType.*;
import static com.tradecore.model.TimeInForce.*;
import static com.tradecore.validation.Rules.*;
import static org.junit.jupiter.api.Assertions.*;

import com.tradecore.concurrency.Engine;
import com.tradecore.engine.Exchange;
import com.tradecore.engine.Reply;
import com.tradecore.model.Holding;
import com.tradecore.model.MarketData;
import com.tradecore.model.Order;
import com.tradecore.model.OrderResult;
import com.tradecore.model.TimeInForce;
import com.tradecore.model.Trade;
import com.tradecore.model.Wallet;
import com.tradecore.persistence.Journal;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

class InvariantTest {
  @org.junit.jupiter.api.io.TempDir Path dir;
  final List<String> users = List.of("A", "B", "C");

  @SuppressWarnings("unchecked")
  <T> T read(Engine e, String s) {
    var r = e.run(s);
    assertTrue(r.ok(), s);
    return (T) r.data();
  }

  @Test
  void randomAndReplay() {
    var random = new Random(1904);
    List<Reply> expected;
    try (var e = new Engine(Clock.systemUTC(), 128, 0, new Journal(dir))) {
      for (String u : users) {
        read(e, "CREATE_USER " + u + " test");
        read(e, "DEPOSIT " + u + " 10000");
        read(e, "ALLOCATE " + u + " TCS 200");
      }
      var target = new HashMap<String, Long>();
      for (int i = 0; i < 400; i++) {
        String u = users.get(random.nextInt(3));
        int p = 8 + random.nextInt(6), q = 1 + random.nextInt(15);
        String tif = TimeInForce.values()[random.nextInt(4)].name();
        List<Order> active = read(e, "OPEN_ORDERS " + u);
        String line =
            switch (random.nextInt(10)) {
              case 0, 1 ->
                  active.isEmpty()
                      ? "market_sell " + u + " TCS " + q
                      : "cancel " + u + " " + active.getFirst().id();
              case 2 ->
                  active.isEmpty()
                      ? "market_buy " + u + " TCS " + q + " 100"
                      : "modify " + u + " " + active.getFirst().id() + " " + p + " " + q;
              default ->
                  (random.nextBoolean() ? "buy " : "sell ") + u + " TCS " + p + " " + q + " " + tif;
            };
        var reply = e.run("@r" + i + " " + line);
        if (reply.data() instanceof OrderResult r) {
          Order o = r.order();
          if (line.startsWith("modify") && reply.ok())
            target.put(
                o.id(), o.executed() - r.trades().stream().mapToLong(Trade::quantity).sum() + q);
          else target.putIfAbsent(o.id(), o.original());
        }
        for (String owner : users) {
          List<Order> all = read(e, "orders " + owner);
          for (Order o : all) {
            assertEquals(target.get(o.id()).longValue(), o.executed() + o.remaining());
            assertTrue(o.executed() <= target.get(o.id()));
          }
        }
        if (i % 73 == 0) {
          e.run("CLOSE_MARKET");
          e.run("OPEN_MARKET");
        }
        verify(e);
      }
      expected = dump(e);
    }
    try (var e = new Engine(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), 128, 0, new Journal(dir))) {
      assertEquals(expected, dump(e));
      verify(e);
    }
  }

  List<Reply> dump(Engine e) {
    var result = new ArrayList<Reply>();
    for (String u : users)
      for (String s : List.of("balance", "holdings", "ledger", "orders"))
        result.add(e.run(s + " " + u));
    for (String s : List.of("book TCS", "trades TCS", "quote TCS", "stats")) result.add(e.run(s));
    return result;
  }

  void verify(Engine e) {
    BigDecimal cash = ZERO;
    long units = 0;
    var bids = new TreeMap<BigDecimal, Long>();
    var asks = new TreeMap<BigDecimal, Long>();
    List<Trade> trades = read(e, "trades TCS");
    var ids = new HashSet<Long>();
    var executed = new HashMap<String, Long>();
    for (var t : trades) {
      assertTrue(ids.add(t.id()));
      assertNotEquals(t.buyer(), t.seller());
      assertEquals(cost(t.price(), t.quantity()), t.value());
      for (String key : List.of(t.buyId(), t.sellId()))
        executed.merge(key, t.quantity(), Long::sum);
    }
    for (String u : users) {
      Wallet w = read(e, "balance " + u);
      Map<String, Holding> h = read(e, "holdings " + u);
      var stock = h.get("TCS");
      assertTrue(w.available().signum() >= 0 && stock.available() >= 0);
      cash = cash.add(w.balance());
      units += stock.quantity();
      BigDecimal held = ZERO;
      long reserved = 0;
      List<Order> rows = read(e, "orders " + u);
      for (var o : rows) {
        assertEquals(o.executed(), executed.getOrDefault(o.id(), 0L).longValue());
        assertTrue(o.remaining() >= 0);
        assertEquals(o.remaining() == 0, o.status() == FILLED);
        if (o.active()) {
          assertEquals(LIMIT, o.type());
          assertTrue(o.tif() == GTC || o.tif() == DAY);
          (o.buy() ? bids : asks).merge(o.price(), o.remaining(), Long::sum);
          if (o.buy()) held = held.add(cost(o.price(), o.remaining()));
          else reserved += o.remaining();
        }
      }
      assertEquals(held, w.reserved());
      assertEquals(reserved, stock.reserved());
    }
    assertEquals(money("30000"), cash);
    assertEquals(600, units);
    Exchange.Depth depth = read(e, "book tcs");
    assertEquals(bids, depth.bids());
    assertEquals(asks, depth.asks());
    MarketData quote = read(e, "quote tcs");
    assertEquals(bids.values().stream().mapToLong(Long::longValue).sum(), quote.buys());
    assertEquals(asks.values().stream().mapToLong(Long::longValue).sum(), quote.sells());
    assertTrue(bids.isEmpty() || asks.isEmpty() || bids.lastKey().compareTo(asks.firstKey()) < 0);
  }
}
