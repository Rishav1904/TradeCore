package com.tradecore;

import com.tradecore.cli.Terminal;
import com.tradecore.concurrency.Engine;
import com.tradecore.persistence.Journal;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.concurrent.CompletionException;

public final class Main {
  public static void main(String[] args) {
    if (args.length > 1) {
      System.err.println("Usage: java -jar target/tradecore.jar [commands.txt]");
      return;
    }
    boolean console = args.length == 0;
    try (var input =
            console
                ? new BufferedReader(new InputStreamReader(System.in))
                : Files.newBufferedReader(Path.of(args[0]));
        var journal = new Journal(Path.of(System.getProperty("tradecore.data", "data")));
        var engine =
            new Engine(
                Clock.systemUTC(), 1024, Integer.getInteger("tradecore.snapshot", 1000), journal)) {
      System.out.println("TRADECORE  |  Simulated exchange  |  INR  |  HELP for commands");
      var terminal = new Terminal(engine, System.out);
      while (true) {
        if (console) {
          System.out.print("tradecore> ");
          System.out.flush();
        }
        String line = input.readLine();
        if (line == null || line.strip().equalsIgnoreCase("EXIT")) break;
        if (!console) System.out.println("> " + line);
        terminal.accept(line.strip());
      }
    } catch (IOException
        | UncheckedIOException
        | CompletionException
        | IllegalArgumentException e) {
      System.err.println("TradeCore stopped. " + e);
      System.exit(1);
    }
  }
}
