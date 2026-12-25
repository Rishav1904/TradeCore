package com.tradecore;

import static com.tradecore.model.TimeInForce.*;
import static com.tradecore.validation.Rules.*;
import static org.junit.jupiter.api.Assertions.*;

import com.tradecore.cli.Terminal;
import com.tradecore.concurrency.Engine;
import com.tradecore.model.Wallet;
import com.tradecore.persistence.Journal;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TerminalTest {
  @org.junit.jupiter.api.io.TempDir Path dir;

  @Test
  void isolated() {
    try (var e = Engine.memory()) {
      var bytes = new ByteArrayOutputStream();
      var terminal = new Terminal(e, new PrintStream(bytes));
      terminal.accept("create_user A example");
      var before = e.run("stats");
      terminal.accept("demo");
      assertEquals(before, e.run("stats"));
      assertTrue(bytes.toString().contains("15 x 105.00 = 1575.00"));
      assertFalse(bytes.toString().contains("ERROR"));
    }
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "buy",
        "deposit",
        "noSuchCommand",
        "@id",
        "@id STATS",
        "market_sell a tcs -1",
        "BUY a tcs 5 1 GTC extra",
        "withdraw a NaN"
      })
  void badInput(String bad) {
    try (var e = Engine.memory()) {
      var bytes = new ByteArrayOutputStream();
      var t = new Terminal(e, new PrintStream(bytes));
      t.accept(bad);
      assertTrue(bytes.toString().contains("ERROR"));
      assertTrue(e.run("stats").ok());
    }
  }

  @Test
  void script() throws Exception {
    Path script = dir.resolve("input.txt");
    Files.writeString(
        script, "# comment\ncreate_user x student\ndeposit X 11.22\nexit\nwithdraw X 1\n");
    var p = process(Main.class, script.toString()).start();
    assertEquals(0, p.waitFor());
    try (var e = new Engine(Clock.systemUTC(), 10, 0, new Journal(dir))) {
      assertEquals(new Wallet(money("11.22"), ZERO), e.run("balance X").data());
    }
  }

  ProcessBuilder process(Class<?> type, String arg) {
    return new ProcessBuilder(
            Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-Dtradecore.data=" + dir,
            "-cp",
            System.getProperty("java.class.path"),
            type.getName(),
            arg)
        .redirectErrorStream(true)
        .redirectOutput(dir.resolve("child.txt").toFile());
  }

  public static class Crash {
    public static void main(String[] args) {
      var e = new Engine(Clock.systemUTC(), 10, 2, new Journal(Path.of(args[0])));
      for (String s :
          List.of(
              "create_user a buyer",
              "create_user b seller",
              "deposit a 100",
              "allocate b tcs 2",
              "sell b tcs 10 1",
              "buy a tcs 10 1",
              "@after withdraw a 5")) if (!e.run(s).ok()) throw new AssertionError();
      Runtime.getRuntime().halt(42);
    }
  }

  @Test
  void abruptExit() throws Exception {
    assertEquals(42, process(Crash.class, dir.toString()).start().waitFor());
    assertTrue(Files.size(dir.resolve("exchange.snap")) > 0);
    try (var e = new Engine(Clock.systemUTC(), 10, 0, new Journal(dir))) {
      assertEquals(money("85"), ((Wallet) e.run("@after withdraw a 5").data()).balance());
      assertEquals(1, ((List<?>) e.run("trades TCS").data()).size());
    }
  }
}
