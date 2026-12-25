package com.tradecore;

import static com.tradecore.model.OrderStatus.*;
import static com.tradecore.model.TimeInForce.*;
import static com.tradecore.validation.Rules.*;
import static org.junit.jupiter.api.Assertions.*;

import com.tradecore.engine.Command;
import com.tradecore.model.Order;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class CommandTest {
  @Test
  void marketDefaults() {
    assertEquals(IOC, Command.parse("market_sell a tcs 2").request().tif());
  }

  @Test
  void invalidMarket() {
    assertThrows(Rejection.class, () -> Command.parse("market_buy a TCS 1 50 DAY").request());
  }

  @Test
  void amendments() {
    var o =
        Order.create("O", Command.parse("buy a tcs 5 10").request(), 1, Instant.EPOCH)
            .fill(2, money("10"), Instant.EPOCH);
    assertEquals(1, o.amend(money("5"), 6, 2, Instant.EPOCH).priority());
    assertEquals(2, o.amend(money("5"), 9, 2, Instant.EPOCH).priority());
    assertThrows(
        IllegalStateException.class,
        () -> o.finish(CANCELLED, Instant.EPOCH).fill(1, money("5"), Instant.EPOCH));
  }
}
