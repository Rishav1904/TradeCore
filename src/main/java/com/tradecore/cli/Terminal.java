package com.tradecore.cli;

import com.tradecore.concurrency.Engine;
import com.tradecore.engine.Exchange;
import com.tradecore.model.Holding;
import com.tradecore.model.Order;
import com.tradecore.model.OrderResult;
import com.tradecore.model.Portfolio;
import com.tradecore.model.Trade;
import com.tradecore.model.Transaction;
import com.tradecore.model.Wallet;
import java.io.PrintStream;
import java.util.List;
import java.util.Map;

public final class Terminal {
  private final Engine engine;
  private final PrintStream out;

  public Terminal(Engine engine, PrintStream out) {
    this.engine = engine;
    this.out = out;
  }

  private static final String DEMO =
      """
CREATE_USER USER1 Rishav
CREATE_USER USER2 Rahul
CREATE_USER USER3 Mira
DEPOSIT USER1 5000
DEPOSIT USER2 5000
ALLOCATE USER3 RELIANCE 100
BUY USER1 RELIANCE 100 10
BUY USER2 RELIANCE 105 20
BOOK RELIANCE
SELL USER3 RELIANCE 103 15
ORDER ORD002
BOOK RELIANCE
BALANCE USER2
HOLDINGS USER2
MODIFY USER1 ORD001 101 8
CANCEL USER1 ORD001
MARKET_SELL USER3 RELIANCE 7 IOC
SELL USER3 RELIANCE 110 10
MARKET_BUY USER1 RELIANCE 11 2000 FOK
MARKET_BUY USER1 RELIANCE 4 440 FOK
BUY USER2 RELIANCE 105 5 DAY
QUOTE RELIANCE
DEPTH RELIANCE 3
CLOSE_MARKET
COMPLETED_ORDERS USER2
OPEN_MARKET
REGISTER_SYMBOL ITC
SYMBOLS
@receipt1 DEPOSIT USER1 50
@receipt1 DEPOSIT USER1 50
WITHDRAW USER1 50
HISTORY USER3
LEDGER USER2
TRADES RELIANCE
OPEN_ORDERS USER3
PORTFOLIO USER1
STATS
""";
  public static final String HELP =
      """
CREATE_USER user name       DEPOSIT user amount      WITHDRAW user amount
ALLOCATE user symbol qty    REGISTER_SYMBOL symbol   SYMBOLS
BUY|SELL user symbol price qty [GTC|IOC|FOK|DAY]
MARKET_BUY user symbol qty maxSpend [IOC|FOK]
MARKET_SELL user symbol qty [IOC|FOK]
MODIFY user orderId price newRemaining     CANCEL user orderId
BALANCE|PORTFOLIO|HOLDINGS|ORDERS|OPEN_ORDERS|COMPLETED_ORDERS|HISTORY|LEDGER user
BOOK|QUOTE|TRADES symbol    DEPTH symbol levels      ORDER orderId
OPEN_MARKET  CLOSE_MARKET  STATS  SAVE  DEMO  HELP  EXIT
Example after funding U1: @req42 BUY U1 TCS 3500 10 DAY
Use @id before a mutation for safe retries. DEMO uses isolated accounts.
""";

  public void accept(String line) {
    if (line.isBlank() || line.startsWith("#")) return;
    if (line.equalsIgnoreCase("HELP")) {
      out.print(HELP);
      return;
    }
    if (line.equalsIgnoreCase("DEMO")) {
      try (var sandbox = Engine.memory()) {
        var t = new Terminal(sandbox, out);
        DEMO.lines()
            .forEach(
                s -> {
                  out.println("demo> " + s);
                  t.accept(s);
                });
      }
      out.println("Demo complete. Original session unchanged.");
      return;
    }
    var r = engine.run(line);
    out.printf("[%d] %s %s%n", r.sequence(), r.ok() ? "OK" : "ERROR", r.message());
    if (r.data() != null) print(r.data());
  }

  private String show(Object x) {
    return x == null ? "-" : x.toString();
  }

  private void print(Object data) {
    switch (data) {
      case Exchange.Depth d -> {
        out.printf("%16s %14s | %16s %14s%n", "BID", "QTY", "ASK", "QTY");
        var b = d.bids().entrySet().iterator();
        var a = d.asks().entrySet().iterator();
        while (b.hasNext() || a.hasNext()) {
          var bid = b.hasNext() ? b.next() : null;
          var ask = a.hasNext() ? a.next() : null;
          out.printf(
              "%16s %14s | %16s %14s%n",
              bid == null ? "" : bid.getKey(),
              bid == null ? "" : bid.getValue(),
              ask == null ? "" : ask.getKey(),
              ask == null ? "" : ask.getValue());
        }
      }
      case OrderResult result -> {
        print(result.order());
        out.printf(
            "Reserved cash=%s shares=%d   Trades=%d%n",
            result.reserved(), result.reservedShares(), result.trades().size());
        result.trades().forEach(this::print);
      }
      case Order o ->
          out.printf(
              "%s %-16s %s %s %s %s @ %s %s  original=%d executed=%d remaining=%d avg=%s%n",
              o.id(),
              o.status(),
              o.user(),
              o.symbol(),
              o.side(),
              o.type(),
              show(o.price()),
              o.tif(),
              o.original(),
              o.executed(),
              o.remaining(),
              show(o.average()));
      case Trade t ->
          out.printf(
              "Trade #%d %s %s(%s) <- %s(%s)  %d x %s = %s  %s%n",
              t.id(),
              t.symbol(),
              t.buyer(),
              t.buyId(),
              t.seller(),
              t.sellId(),
              t.quantity(),
              t.price(),
              t.value(),
              t.time());
      case Wallet w ->
          out.printf(
              "INR balance=%s reserved=%s available=%s%n",
              w.balance(), w.reserved(), w.available());
      case Portfolio p ->
          out.printf(
              "Cash=%s shares=%s total marked=%s unpriced=%s%n",
              p.cash(), p.markedShares(), p.cash().add(p.markedShares()), p.unpriced());
      case Map<?, ?> rows -> {
        out.printf("%-16s %14s %14s %14s%n", "SYMBOL", "OWNED", "RESERVED", "AVAILABLE");
        rows.forEach(
            (s, v) -> {
              Holding h = (Holding) v;
              out.printf("%-16s %14d %14d %14d%n", s, h.quantity(), h.reserved(), h.available());
            });
      }
      case List<?> rows -> {
        if (rows.isEmpty()) out.println("(empty)");
        else rows.forEach(this::print);
      }
      case Transaction t ->
          out.printf(
              "%6d %-10s trade=%-6d INR %14s %12s %+8d %s%n",
              t.sequence(), t.kind(), t.tradeId(), t.cash(), t.symbol(), t.shares(), t.time());
      default -> out.println(data);
    }
  }
}
