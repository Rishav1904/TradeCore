package com.tradecore;

import static com.tradecore.validation.Rules.*;
import static org.junit.jupiter.api.Assertions.*;

import com.tradecore.concurrency.Engine;
import com.tradecore.engine.Reply;
import com.tradecore.model.Wallet;
import com.tradecore.persistence.Journal;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import org.junit.jupiter.api.Test;

class MoreRecoveryTest {
  @org.junit.jupiter.api.io.TempDir Path dir;

  Engine start() {
    return new Engine(Clock.systemUTC(), 50, 0, new Journal(dir));
  }

  @Test
  void truncatedPayload() throws Exception {
    try (var e = start()) {
      e.run("create_user A name");
      e.run("deposit a 10");
    }
    var p = dir.resolve("exchange.wal");
    try (var f = java.nio.channels.FileChannel.open(p, StandardOpenOption.WRITE)) {
      f.truncate(f.size() - 1);
    }
    try (var e = start()) {
      assertEquals(new Wallet(ZERO, ZERO), e.run("balance a").data());
      e.run("deposit a 5");
    }
    try (var e = start()) {
      assertEquals(new Wallet(money("5"), ZERO), e.run("balance a").data());
    }
  }

  @Test
  void invalidLength() throws Exception {
    try (var e = start()) {
      e.run("create_user A name");
    }
    var p = dir.resolve("exchange.wal");
    byte[] bytes = Files.readAllBytes(p);
    bytes[7] ^= 4;
    Files.write(p, bytes);
    assertThrows(UncheckedIOException.class, this::start);
  }

  @Test
  void savedReceiptAndMarket() {
    Reply prior;
    try (var e = start()) {
      e.run("create_user A name");
      e.run("deposit a 5");
      prior = e.run("@test buy a TCS 1 2");
      e.run("close_market");
      e.run("save");
    }
    try (var e = start()) {
      assertEquals(prior, e.run("@test BUY A TCS 1 2"));
      assertFalse(e.run("buy A TCS 1 1").ok());
      assertEquals(money("2"), ((Wallet) e.run("balance A").data()).reserved());
    }
  }

  @Test
  void exclusive() {
    try (var e = start()) {
      assertThrows(java.nio.channels.OverlappingFileLockException.class, this::start);
      assertTrue(e.run("stats").ok());
    }
  }
}
