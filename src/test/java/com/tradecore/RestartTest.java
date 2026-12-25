package com.tradecore;

import static com.tradecore.model.OrderStatus.*;
import static com.tradecore.validation.Rules.*;
import static org.junit.jupiter.api.Assertions.*;

import com.tradecore.concurrency.Engine;
import com.tradecore.engine.Reply;
import com.tradecore.model.MarketData;
import com.tradecore.model.Order;
import com.tradecore.model.OrderResult;
import com.tradecore.model.Wallet;
import com.tradecore.persistence.Journal;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RestartTest {
  @TempDir Path dir;

  Engine start() {
    return new Engine(Clock.systemUTC(), 256, 0, new Journal(dir));
  }

  Path log() {
    return dir.resolve("exchange.wal");
  }

  void seed(Engine e) {
    for (String s :
        List.of(
            "create_user a A",
            "create_user b B",
            "deposit a 100",
            "allocate b TCS 10",
            "buy a tcs 10 3",
            "buy a tcs 10 4")) assertTrue(e.run(s).ok());
  }

  @Test
  void snapshotAndTail() throws Exception {
    Reply fill;
    try (var e = start()) {
      seed(e);
      e.run("save");
      fill = e.run("@X market_sell b tcs 5");
    }
    try (var e = start()) {
      assertEquals(fill, e.run("@X market_sell b tcs 5"));
      assertEquals(FILLED, ((Order) e.run("order ORD001").data()).status());
      assertEquals(2, ((Order) e.run("order ORD002").data()).remaining());
      assertEquals("ORD004", ((OrderResult) e.run("buy a tcs 1 1").data()).order().id());
    }
  }

  @Test
  void brokenSnapshot() throws Exception {
    try (var e = start()) {
      seed(e);
      e.run("save");
    }
    Files.write(dir.resolve("exchange.snap"), new byte[3]);
    try (var e = start()) {
      assertEquals(7, ((MarketData) e.run("quote TCS").data()).buys());
    }
  }

  @Test
  void tornTail() throws Exception {
    try (var e = start()) {
      seed(e);
    }
    long n = Files.size(log());
    Files.write(log(), new byte[7], StandardOpenOption.APPEND);
    try (var e = start()) {
      assertEquals(n, Files.size(log()));
      assertEquals(6, e.run("stats").sequence());
    }
  }

  @Test
  void badLog() throws Exception {
    try (var e = start()) {
      seed(e);
      e.run("save");
    }
    var bytes = Files.readAllBytes(log());
    bytes[22] ^= 1;
    Files.write(log(), bytes);
    assertThrows(UncheckedIOException.class, this::start);
  }

  @Test
  void writeFailure() {
    var journal = new Journal(dir);
    try (var e = new Engine(Clock.systemUTC(), 2, 0, journal)) {
      journal.close();
      assertThrows(CompletionException.class, () -> e.run("create_user a A"));
      assertThrows(CompletionException.class, () -> e.run("stats"));
    }
  }

  @Test
  void deduplicate() throws Exception {
    try (var e = start()) {
      seed(e);
      var f = e.submit("@one withdraw a 10");
      assertEquals(f.get(), e.submit("@one withdraw a 10").get());
      assertFalse(e.run("@one withdraw a 11").ok());
      assertEquals(money("90"), ((Wallet) e.run("balance a").data()).balance());
    }
  }
}
