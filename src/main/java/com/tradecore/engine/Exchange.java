package com.tradecore.engine;

import static com.tradecore.model.OrderStatus.*;
import static com.tradecore.model.OrderType.*;
import static com.tradecore.model.TimeInForce.*;
import static com.tradecore.validation.Rules.*;

import com.tradecore.model.EngineStatistics;
import com.tradecore.model.Order;
import com.tradecore.model.OrderResult;
import com.tradecore.model.OrderStatus;
import com.tradecore.model.Portfolio;
import com.tradecore.model.Trade;
import com.tradecore.model.Transaction;
import com.tradecore.model.User;
import com.tradecore.orderbook.OrderBook;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Confined to the engine thread. Replies contain only immutable values. */
public final class Exchange implements Serializable {
  private static final long serialVersionUID = 1L;
  private final Map<String, Account> accounts = new TreeMap<>();
  private final Map<String, OrderBook> books = new TreeMap<>();
  private final Map<String, Long> supply = new HashMap<>();
  private final Map<String, Order> active = new HashMap<>();
  private final LinkedHashMap<String, Order> orders = new LinkedHashMap<>();
  private final List<Trade> trades = new ArrayList<>();
  private final List<Transaction> ledger = new ArrayList<>();

  private record Receipt(String payload, Reply reply) implements Serializable {}

  private final Map<String, Receipt> receipts = new HashMap<>();
  private boolean open = true;
  private long sequence, orderId, execution;

  public Exchange() {
    for (String s : List.of("RELIANCE", "TCS", "INFY", "HDFCBANK", "WIPRO"))
      books.put(s, new OrderBook());
  }

  public long sequence() {
    return sequence;
  }

  public Reply previous(Command c) {
    Receipt old = receipts.get(c.requestId());
    if (old == null) return null;
    return old.payload.equals(payload(c))
        ? old.reply
        : new Reply(sequence, false, "Request ID already used with another payload", null);
  }

  private String payload(Command c) {
    return c.name() + " " + String.join(" ", c.args());
  }

  public Reply apply(Command c, Instant now) {
    if (c.mutating()) {
      Reply prior = previous(c);
      if (prior != null) return prior;
      sequence = Math.incrementExact(sequence);
    }
    Reply result;
    try {
      result = new Reply(sequence, true, c.name(), dispatch(c, now));
    } catch (RejectedOrder e) {
      result = new Reply(sequence, false, e.getMessage(), e.details);
    } catch (Rejection e) {
      result = new Reply(sequence, false, e.getMessage(), null);
    }
    if (c.requestId() != null) receipts.put(c.requestId(), new Receipt(payload(c), result));
    return result;
  }

  private static final class RejectedOrder extends Rejection {
    final OrderResult details;

    RejectedOrder(String reason, OrderResult details) {
      super(reason);
      this.details = details;
    }
  }

  private Account account(String id) {
    var a = accounts.get(id);
    check(a != null, "Unknown user " + id);
    return a;
  }

  private OrderBook book(String s) {
    var b = books.get(s);
    check(b != null, "Unknown symbol " + s);
    return b;
  }

  private Order owned(Command c) {
    var o = active.get(c.arg(1));
    check(o != null, "Unknown or inactive order");
    check(o.user().equals(c.arg(0)), "Order belongs to another user");
    return o;
  }

  public record Depth(Map<BigDecimal, Long> bids, Map<BigDecimal, Long> asks) {}

  private Object dispatch(Command c, Instant now) {
    String id = c.args().isEmpty() ? "" : c.arg(0);
    return switch (c.name()) {
      case "CREATE_USER" -> {
        check(id.matches("[A-Z0-9_]{1,32}"), "Invalid user ID");
        check(!accounts.containsKey(id), "User already exists");
        User u = new User(id, String.join(" ", c.args().subList(1, c.args().size())));
        accounts.put(id, new Account(u));
        yield u;
      }
      case "REGISTER_SYMBOL" -> {
        check(
            id.matches("[A-Z][A-Z0-9]{0,19}") && !books.containsKey(id),
            "Invalid or duplicate symbol");
        books.put(id, new OrderBook());
        yield id;
      }
      case "DEPOSIT", "WITHDRAW" -> {
        var a = account(id);
        var cash = money(c.arg(1));
        if (c.name().equals("WITHDRAW")) {
          check(a.wallet().available().compareTo(cash) >= 0, "Insufficient available funds");
          cash = cash.negate();
        }
        post(id, c.name(), 0, cash, "-", 0, now);
        yield a.wallet();
      }
      case "ALLOCATE" -> {
        account(id);
        String s = c.arg(1);
        book(s);
        long q = quantity(c.arg(2)), issued = supply.getOrDefault(s, 0L);
        check(q <= Long.MAX_VALUE - issued, "Share supply overflow");
        supply.put(s, issued + q);
        post(id, "ALLOCATE", 0, ZERO, s, q, now);
        yield account(id).holding(s);
      }
      case "BUY", "SELL", "MARKET_BUY", "MARKET_SELL" -> {
        var r = c.request();
        account(id);
        book(r.symbol());
        String key = String.format(Locale.ROOT, "ORD%03d", orderId = Math.incrementExact(orderId));
        var incoming = Order.create(key, r, sequence, now);
        try {
          yield execute(incoming, null, r.cap(), now);
        } catch (Rejection e) {
          throw new RejectedOrder(
              e.getMessage(), result(incoming.finish(REJECTED, now), List.of()));
        }
      }
      case "MODIFY" -> {
        var old = owned(c);
        long q = quantity(c.arg(3));
        check(q <= Long.MAX_VALUE - old.executed(), "Order quantity overflow");
        yield execute(old.amend(money(c.arg(2)), q, sequence, now), old, null, now);
      }
      case "CANCEL" -> stop(owned(c), CANCELLED, now);
      case "CLOSE_MARKET" -> {
        open = false;
        int expired = 0;
        for (Order o : List.copyOf(active.values()))
          if (o.tif() == DAY) {
            stop(o, EXPIRED, now);
            expired++;
          }
        yield "Closed. Expired " + expired;
      }
      case "OPEN_MARKET" -> {
        open = true;
        yield "Open";
      }
      case "BALANCE" -> account(id).wallet();
      case "HOLDINGS" -> account(id).holdings();
      case "PORTFOLIO" -> portfolio(account(id));
      case "ORDER" -> {
        check(orders.containsKey(id), "Order not found");
        yield orders.get(id);
      }
      case "ORDERS", "OPEN_ORDERS", "COMPLETED_ORDERS" -> {
        account(id);
        yield orders.values().stream()
            .filter(
                o ->
                    o.user().equals(id)
                        && (c.name().equals("ORDERS")
                            || o.active() == c.name().equals("OPEN_ORDERS")))
            .toList();
      }
      case "BOOK", "DEPTH" -> {
        var b = book(id);
        int n =
            c.name().equals("BOOK")
                ? Integer.MAX_VALUE
                : (int) Math.min(Integer.MAX_VALUE, quantity(c.arg(1)));
        yield new Depth(b.depth(true, n), b.depth(false, n));
      }
      case "QUOTE" -> book(id).quote();
      case "HISTORY" -> {
        account(id);
        yield trades.stream().filter(t -> t.buyer().equals(id) || t.seller().equals(id)).toList();
      }
      case "TRADES" -> {
        book(id);
        yield trades.stream().filter(t -> t.symbol().equals(id)).toList();
      }
      case "LEDGER" -> {
        account(id);
        yield ledger.stream().filter(t -> t.user().equals(id)).toList();
      }
      case "SYMBOLS" -> List.copyOf(books.keySet());
      case "STATS" ->
          new EngineStatistics(
              sequence,
              accounts.size(),
              orders.size(),
              active.size(),
              trades.size(),
              ledger.size(),
              open);
      default -> throw new Rejection("Unsupported engine command");
    };
  }

  private Portfolio portfolio(Account a) {
    var unknown = new ArrayList<String>();
    var value = ZERO;
    for (var e : a.holdings().entrySet()) {
      if (e.getValue().quantity() == 0) continue;
      BigDecimal price = book(e.getKey()).quote().last();
      if (price == null) unknown.add(e.getKey());
      else value = value.add(cost(price, e.getValue().quantity()));
    }
    return new Portfolio(a.wallet().balance(), value, unknown);
  }

  private void post(
      String user,
      String kind,
      long trade,
      BigDecimal cash,
      String symbol,
      long units,
      Instant now) {
    account(user).move(cash, symbol, units);
    ledger.add(new Transaction(sequence, now, user, kind, trade, cash, symbol, units));
  }

  private void replace(Order old, Order next) {
    if (old != null) {
      account(old.user()).reserve(old, -old.remaining());
      active.remove(old.id());
    }
    if (next != null) {
      account(next.user()).reserve(next, next.remaining());
      active.put(next.id(), next);
    }
    book(old == null ? next.symbol() : old.symbol()).replace(old, next);
  }

  private OrderResult result(Order o, List<Trade> fills) {
    orders.put(o.id(), o);
    var a = account(o.user());
    return new OrderResult(o, fills, a.wallet().reserved(), a.holding(o.symbol()).reserved());
  }

  private OrderResult stop(Order o, OrderStatus status, Instant time) {
    replace(o, null);
    return result(o.finish(status, time), List.of());
  }

  private OrderResult execute(Order o, Order old, BigDecimal cap, Instant now) {
    check(open, "Market closed");
    var a = account(o.user());
    var b = book(o.symbol());
    long prior = old == null ? 0 : old.remaining();
    if (o.buy()) {
      BigDecimal available = a.wallet().available();
      if (old != null) available = available.add(cost(old.price(), prior));
      if (o.type() == LIMIT)
        check(available.compareTo(cost(o.price(), o.remaining())) >= 0, "Insufficient funds");
      else cap = cap.min(available);
    } else check(a.holding(o.symbol()).available() + prior >= o.remaining(), "Insufficient shares");
    var plan = b.plan(o, cap);
    if (o.tif() == FOK && plan.left() != 0) return result(o.finish(CANCELLED, now), List.of());
    boolean rest = !plan.self() && (o.tif() == GTC || o.tif() == DAY);
    if (old != null && plan.self()) throw new Rejection("Amendment would self-trade");
    if (rest)
      check(plan.left() <= Long.MAX_VALUE - (b.total(o.buy()) - prior), "Book quantity overflow");
    check(plan.fills().size() <= Long.MAX_VALUE - execution, "Execution counter exhausted");
    // Commit starts here. No business validation may fail after this point.
    if (old != null && old.priority() == o.priority()) {
      Order reduced = o.finish(o.executed() == 0 ? OPEN : PARTIALLY_FILLED, now);
      replace(old, reduced);
      return result(reduced, List.of());
    }
    if (old != null) replace(old, null);
    if (o.type() == LIMIT || !o.buy()) a.reserve(o, o.remaining());
    var fills = new ArrayList<Trade>();
    for (var fill : plan.fills()) {
      var maker = fill.maker();
      long q = fill.quantity();
      var value = cost(maker.price(), q);
      var updated = maker.fill(q, value, now);
      replace(maker, updated.active() ? updated : null);
      orders.put(maker.id(), updated);
      if (o.type() == LIMIT || !o.buy()) a.reserve(o, -q);
      Order buy = o.buy() ? o : maker, sell = o.buy() ? maker : o;
      long tid = ++execution;
      var trade =
          new Trade(
              tid,
              buy.id(),
              sell.id(),
              buy.user(),
              sell.user(),
              o.symbol(),
              maker.price(),
              q,
              value,
              now,
              tid);
      post(buy.user(), "BUY", tid, value.negate(), o.symbol(), q, now);
      post(sell.user(), "SELL", tid, value, o.symbol(), -q, now);
      o = o.fill(q, value, now);
      b.record(trade);
      trades.add(trade);
      fills.add(trade);
    }
    if (o.remaining() > 0) {
      if (o.type() == LIMIT || !o.buy()) a.reserve(o, -o.remaining());
      o = o.finish(rest ? (o.executed() > 0 ? PARTIALLY_FILLED : OPEN) : CANCELLED, now);
      if (rest) replace(null, o);
    }
    return result(o, fills);
  }
}
