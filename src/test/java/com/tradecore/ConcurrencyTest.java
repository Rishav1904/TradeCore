package com.tradecore;

import static com.tradecore.validation.Rules.*;
import static org.junit.jupiter.api.Assertions.*;

import com.tradecore.concurrency.Engine;
import com.tradecore.engine.Reply;
import com.tradecore.model.EngineStatistics;
import com.tradecore.model.OrderResult;
import com.tradecore.model.Wallet;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;

@org.junit.jupiter.api.Timeout(20)
class ConcurrencyTest {
  Engine e = Engine.memory();

  @org.junit.jupiter.api.BeforeEach
  void start() {
    for (var s :
        List.of(
            "CREATE_USER A buyer", "CREATE_USER B seller", "DEPOSIT A 100", "ALLOCATE B TCS 100"))
      assertTrue(e.run(s).ok());
  }

  @org.junit.jupiter.api.AfterEach
  void close() {
    e.close();
  }

  List<Reply> race(IntFunction<String> command) throws Exception {
    var start = new CountDownLatch(1);
    var tasks = new ArrayList<Future<Reply>>();
    try (var pool = Executors.newFixedThreadPool(8)) {
      for (int i = 0; i < 100; i++) {
        String line = command.apply(i);
        tasks.add(
            pool.submit(
                () -> {
                  start.await();
                  return e.run(line);
                }));
      }
      start.countDown();
      var results = new ArrayList<Reply>();
      for (var f : tasks) results.add(f.get());
      return results;
    }
  }

  Wallet balance() {
    return (Wallet) e.run("balance A").data();
  }

  @Test
  void concurrentBuys() throws Exception {
    var results = race(i -> "BUY A TCS 1 1");
    assertEquals(100, results.stream().map(Reply::sequence).distinct().count());
    assertEquals(ZERO, balance().available());
    var fills = ((OrderResult) e.run("market_sell B TCS 100").data()).trades();
    assertEquals(100, fills.size());
    for (int i = 0; i < 100; i++)
      assertEquals(String.format(Locale.ROOT, "ORD%03d", i + 1), fills.get(i).buyId());
  }

  @Test
  void concurrentSales() throws Exception {
    assertEquals(50, race(i -> "SELL B TCS 1 2").stream().filter(Reply::ok).count());
  }

  @Test
  void mixed() throws Exception {
    race(i -> i % 2 == 0 ? "BUY A TCS 1 1" : "SELL B TCS 1 1");
    var stats = (EngineStatistics) e.run("stats").data();
    assertEquals(50, stats.trades());
    assertEquals(0, stats.active());
  }

  @Test
  void cancels() throws Exception {
    e.run("buy A tcs 1 1");
    assertEquals(1, race(i -> "cancel A ORD001").stream().filter(Reply::ok).count());
    assertEquals(ZERO, balance().reserved());
  }

  @Test
  void withdrawals() throws Exception {
    assertEquals(25, race(i -> "withdraw A 4").stream().filter(Reply::ok).count());
    assertEquals(ZERO, balance().balance());
  }

  @Test
  void crossSymbol() throws Exception {
    assertEquals(
        10,
        race(i -> "buy A " + (i % 2 == 0 ? "TCS" : "INFY") + " 10 1").stream()
            .filter(Reply::ok)
            .count());
    assertEquals(ZERO, balance().available());
  }

  @Test
  void duplicate() throws Exception {
    assertEquals(1, race(i -> "@id buy A infy 10 1").stream().distinct().count());
    assertEquals(money("10"), balance().reserved());
  }

  @Test
  void drain() throws Exception {
    var futures = new ArrayList<Future<Reply>>();
    for (int i = 0; i < 100; i++) futures.add(e.submit("deposit a 1"));
    e.close();
    for (var f : futures) assertTrue(f.get().ok());
    assertThrows(RejectedExecutionException.class, () -> e.submit("stats"));
  }

  @Test
  void saturation() throws Exception {
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    Clock blocked =
        new Clock() {
          public ZoneId getZone() {
            return ZoneOffset.UTC;
          }

          public Clock withZone(ZoneId z) {
            return Clock.fixed(Instant.EPOCH, z);
          }

          public Instant instant() {
            entered.countDown();
            try {
              release.await();
            } catch (InterruptedException ex) {
              throw new AssertionError(ex);
            }
            return Instant.EPOCH;
          }
        };
    try (var engine = new Engine(blocked, 1, 0, null)) {
      var first = engine.submit("create_user A A");
      try {
        entered.await();
        var second = engine.submit("deposit A 1");
        assertFalse(second.cancel(true));
        assertThrows(RejectedExecutionException.class, () -> engine.submit("deposit A 1"));
      } finally {
        release.countDown();
      }
      assertTrue(first.get().ok());
    }
  }
}
