package com.tradecore.engine;

import static com.tradecore.model.OrderType.*;
import static com.tradecore.model.TimeInForce.*;
import static com.tradecore.validation.Rules.*;

import com.tradecore.model.OrderRequest;
import com.tradecore.model.OrderSide;
import com.tradecore.model.TimeInForce;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public record Command(String name, List<String> args, String requestId) {
  public Command {
    args = List.copyOf(args);
  }

  public String arg(int i) {
    return args.get(i);
  }

  public static Command parse(String line) {
    check(
        line != null && !line.isBlank() && line.length() <= 1024 && line.matches("[ -~\\t]+"),
        "Expected a command of up to 1024 ASCII characters");
    var words = new ArrayList<>(Arrays.asList(line.strip().split("\\s+")));
    String id = null;
    if (words.getFirst().startsWith("@")) {
      id = words.removeFirst().substring(1);
      check(id.matches("[A-Za-z0-9_-]{1,64}") && !words.isEmpty(), "Use @requestId COMMAND ...");
    }
    String name = words.removeFirst().toUpperCase(Locale.ROOT);
    for (int i = 0; i < words.size(); i++)
      if (!name.equals("CREATE_USER") || i == 0)
        words.set(i, words.get(i).toUpperCase(Locale.ROOT));
    int n = words.size();
    boolean valid =
        switch (name) {
          case "OPEN_MARKET", "CLOSE_MARKET", "STATS", "SYMBOLS", "SAVE" -> n == 0;
          case "REGISTER_SYMBOL",
                  "BALANCE",
                  "PORTFOLIO",
                  "HOLDINGS",
                  "ORDER",
                  "ORDERS",
                  "OPEN_ORDERS",
                  "COMPLETED_ORDERS",
                  "BOOK",
                  "QUOTE",
                  "TRADES",
                  "HISTORY",
                  "LEDGER" ->
              n == 1;
          case "CREATE_USER" -> n >= 2;
          case "DEPOSIT", "WITHDRAW", "CANCEL", "DEPTH" -> n == 2;
          case "ALLOCATE" -> n == 3;
          case "MODIFY" -> n == 4;
          case "BUY", "SELL", "MARKET_BUY" -> n == 4 || n == 5;
          case "MARKET_SELL" -> n == 3 || n == 4;
          default -> throw new Rejection("Unknown command. Type HELP");
        };
    check(valid, "Wrong arguments for " + name + ". Type HELP");
    var cmd = new Command(name, words, id);
    check(id == null || cmd.mutating(), "Request IDs apply to mutations only");
    return cmd;
  }

  public boolean mutating() {
    return switch (name) {
      case "CREATE_USER",
              "DEPOSIT",
              "WITHDRAW",
              "ALLOCATE",
              "BUY",
              "SELL",
              "MARKET_BUY",
              "MARKET_SELL",
              "CANCEL",
              "MODIFY",
              "OPEN_MARKET",
              "CLOSE_MARKET",
              "REGISTER_SYMBOL" ->
          true;
      default -> false;
    };
  }

  public OrderRequest request() {
    boolean market = name.startsWith("MARKET"), buy = name.endsWith("BUY");
    int required = market && !buy ? 3 : 4;
    TimeInForce tif = market ? IOC : GTC;
    if (args.size() > required)
      try {
        tif = TimeInForce.valueOf(arg(required));
      } catch (IllegalArgumentException e) {
        throw new Rejection("Expected GTC, IOC, FOK or DAY");
      }
    check(!market || tif == IOC || tif == FOK, "Market orders require IOC or FOK");
    return new OrderRequest(
        arg(0),
        arg(1),
        buy ? OrderSide.BUY : OrderSide.SELL,
        market ? MARKET : LIMIT,
        market ? null : money(arg(2)),
        quantity(arg(market ? 2 : 3)),
        tif,
        market && buy ? money(arg(3)) : null);
  }
}
