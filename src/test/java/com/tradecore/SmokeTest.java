package com.tradecore;

class SmokeTest {
  @org.junit.jupiter.api.Test
  void version() {
    org.junit.jupiter.api.Assertions.assertTrue(Runtime.version().feature() >= 21);
  }
}
