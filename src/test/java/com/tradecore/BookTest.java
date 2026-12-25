package com.tradecore;

import static com.tradecore.model.OrderStatus.*;
import static com.tradecore.model.OrderType.*;
import static com.tradecore.model.TimeInForce.*;
import static com.tradecore.validation.Rules.*;
import static org.junit.jupiter.api.Assertions.*;

import com.tradecore.model.Order;
import com.tradecore.model.OrderRequest;
import com.tradecore.model.OrderSide;
import com.tradecore.orderbook.OrderBook;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class BookTest {
  Order order(int i, String price, OrderSide side) {
    return Order.create(
            "O" + i,
            new OrderRequest("U" + i, "TCS", side, LIMIT, money(price), 5, GTC, null),
            i,
            Instant.EPOCH)
        .finish(OPEN, Instant.EPOCH);
  }

  @Test
  void planPreservesFifo() {
    var b = new OrderBook();
    for (int i = 1; i <= 3; i++) b.replace(null, order(i, i == 1 ? "11" : "10", OrderSide.SELL));
    var incoming = order(4, "12", OrderSide.BUY);
    assertEquals("O2", b.plan(incoming, null).fills().getFirst().maker().id());
    assertEquals(15, b.total(false));
    assertEquals(money("10"), b.quote().ask());
  }
}
