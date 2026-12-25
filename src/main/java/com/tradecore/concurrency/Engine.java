package com.tradecore.concurrency;

import static com.tradecore.validation.Rules.*;

import com.tradecore.engine.Command;
import com.tradecore.engine.Exchange;
import com.tradecore.engine.Reply;
import com.tradecore.persistence.Journal;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** One owner for all symbols, including balance reads and checkpoints. */
public final class Engine implements AutoCloseable {
  private final ThreadPoolExecutor worker;
  private final Clock clock;
  private final Journal journal;
  private final Exchange exchange;
  private final int interval;
  private Throwable failure;

  public Engine(Clock clock, int capacity, int interval, Journal journal) {
    if (capacity < 1 || interval < 0) throw new IllegalArgumentException("Invalid engine settings");
    this.clock = Objects.requireNonNull(clock);
    this.interval = interval;
    this.journal = journal;
    exchange = journal == null ? new Exchange() : journal.recover();
    worker =
        new ThreadPoolExecutor(
            1,
            1,
            0,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(capacity),
            Thread.ofPlatform().name("tradecore-writer").factory(),
            new ThreadPoolExecutor.AbortPolicy());
  }

  public static Engine memory() {
    return new Engine(Clock.systemUTC(), 1024, 0, null);
  }

  public Future<Reply> submit(String line) {
    // Return a non-cancellable view. A client timeout cannot revoke accepted work.
    var task =
        new FutureTask<Reply>(
            () -> {
              try {
                return process(line);
              } catch (RuntimeException | Error fatal) {
                failure = fatal;
                throw fatal;
              }
            });
    worker.execute(task);
    return new Pending(task);
  }

  // Do not expose the Runnable FutureTask to producers, even through a downcast.
  private static final class Pending implements Future<Reply> {
    private final Future<Reply> work;

    Pending(Future<Reply> work) {
      this.work = work;
    }

    public boolean cancel(boolean interrupt) {
      return false;
    }

    public boolean isCancelled() {
      return false;
    }

    public boolean isDone() {
      return work.isDone();
    }

    public Reply get() throws ExecutionException, InterruptedException {
      return work.get();
    }

    public Reply get(long timeout, TimeUnit unit)
        throws ExecutionException, InterruptedException, TimeoutException {
      return work.get(timeout, unit);
    }
  }

  public Reply run(String line) {
    try {
      return submit(line).get();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrupted. Command may still commit.", e);
    } catch (ExecutionException e) {
      throw new CompletionException(e.getCause());
    }
  }

  private Reply process(String line) {
    if (failure != null)
      throw new IllegalStateException("Engine stopped after failure. Reopen the journal.", failure);
    Command c;
    try {
      c = Command.parse(line);
    } catch (Rejection e) {
      return new Reply(exchange.sequence(), false, e.getMessage(), null);
    }
    if (c.name().equals("SAVE")) {
      if (journal != null) journal.snapshot(exchange);
      return new Reply(
          exchange.sequence(), journal != null, journal == null ? "Memory mode" : "Saved", null);
    }
    if (!c.mutating()) return exchange.apply(c, Instant.EPOCH);
    var prior = exchange.previous(c);
    if (prior != null) return prior;
    Instant now = clock.instant();
    if (journal != null) journal.append(Math.incrementExact(exchange.sequence()), now, line);
    var reply = exchange.apply(c, now);
    if (journal != null && interval > 0 && exchange.sequence() % interval == 0)
      journal.snapshot(exchange);
    return reply;
  }

  @Override
  public synchronized void close() {
    worker.shutdown();
    boolean interrupted = false;
    while (!worker.isTerminated())
      try {
        worker.awaitTermination(1, TimeUnit.DAYS);
      } catch (InterruptedException e) {
        interrupted = true;
      }
    if (interrupted) Thread.currentThread().interrupt();
    if (journal != null) journal.close();
  }
}
