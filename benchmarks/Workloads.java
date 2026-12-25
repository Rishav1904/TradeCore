package com.tradecore.bench;

import com.tradecore.concurrency.Engine;
import com.tradecore.engine.Command;
import com.tradecore.engine.Exchange;
import com.tradecore.engine.Reply;
import com.tradecore.persistence.Journal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;

@BenchmarkMode(Mode.SingleShotTime)
@Warmup(iterations = 5)
@Measurement(iterations = 15)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Fork(
    value = 1,
    jvmArgsAppend = {"-Xms256m", "-Xmx1g"})
public class Workloads {
  static Reply apply(Exchange x, String line) {
    var reply = x.apply(Command.parse(line), Instant.EPOCH);
    if (!reply.ok()) throw new IllegalStateException(reply.message());
    return reply;
  }

  static String seed(int i) {
    return switch (i) {
      case -3 -> "CREATE_USER B Buyer";
      case -2 -> "CREATE_USER S Seller";
      case -1 -> "DEPOSIT B 1000000000";
      case 0 -> "ALLOCATE S TCS 10000000";
      default -> "BUY B TCS " + (100 + i % 50) + " 2";
    };
  }

  @State(Scope.Benchmark)
  public static class Book {
    @Param({"1000", "10000", "100000"})
    public int size;

    Exchange x;
    int next;

    @Setup(Level.Trial)
    public void start() {
      x = new Exchange();
      for (int i = -3; i <= size; i++) apply(x, seed(i));
      next = 100;
    }

    String id() {
      return "ORD" + next++;
    }
  }

  @Benchmark
  public Reply insert(Book b) {
    return apply(b.x, "BUY B TCS 100 1");
  }

  @Benchmark
  public Reply exact(Book b) {
    return apply(b.x, "SELL S TCS 100 2");
  }

  @State(Scope.Benchmark)
  public static class Partial extends Book {
    @Setup(Level.Iteration)
    public void maker() {
      apply(x, "BUY B TCS 160 1000");
    }
  }

  @Benchmark
  public Reply partial(Partial b) {
    return apply(b.x, "SELL S TCS 160 1");
  }

  @Benchmark
  public Reply cancel(Book b) {
    return apply(b.x, "CANCEL B " + b.id());
  }

  @Benchmark
  public Reply modify(Book b) {
    return apply(b.x, "MODIFY B " + b.id() + " 90 1");
  }

  @Benchmark
  @BenchmarkMode({Mode.SampleTime, Mode.Throughput})
  @OutputTimeUnit(TimeUnit.SECONDS)
  @Warmup(iterations = 3, time = 1)
  @Measurement(iterations = 5, time = 1)
  public Reply lookup(Book b) {
    return apply(b.x, "ORDER ORD100");
  }

  @State(Scope.Benchmark)
  public static class Sweep extends Book {
    @Setup(Level.Iteration)
    public void levels() {
      for (int p = 160; p < 163; p++) apply(x, "BUY B TCS " + p + " 1");
    }
  }

  @Benchmark
  public Reply multi(Sweep b) {
    return apply(b.x, "SELL S TCS 160 3");
  }

  static void clean(Path dir) throws Exception {
    try (var files = Files.list(dir)) {
      for (Path p : files.toList()) Files.delete(p);
    }
    Files.delete(dir);
  }

  @State(Scope.Benchmark)
  public static class Fileset {
    @Param({"1000", "10000", "100000"})
    public int size;

    Path dir;
    Exchange x;
    Journal journal;

    @Setup
    public void setup() throws Exception {
      dir = Files.createTempDirectory("tc-bench");
      x = new Exchange();
      journal = new Journal(dir);
      for (int i = -3; i <= size; i++) {
        String s = seed(i);
        journal.append(x.sequence() + 1, Instant.EPOCH, s);
        apply(x, s);
      }
      journal.close();
      journal = new Journal(dir);
      x = journal.recover();
    }

    @TearDown
    public void end() throws Exception {
      journal.close();
      clean(dir);
    }
  }

  @Benchmark
  public void snapshot(Fileset f) {
    f.journal.snapshot(f.x);
  }

  @Benchmark
  public Exchange replay(Fileset f) {
    return f.journal.recover();
  }

  @State(Scope.Benchmark)
  public static class Clients {
    @Param({"1000", "10000", "100000"})
    public int size;

    @Param({"false", "true"})
    public boolean durable;

    Engine engine;
    Path dir;

    @Setup
    public void setup() throws Exception {
      dir = Files.createTempDirectory("tc-clients");
      engine = new Engine(Clock.systemUTC(), 1024, 0, durable ? new Journal(dir) : null);
      for (int i = -3; i <= size; i++)
        if (!engine.run(seed(i)).ok()) throw new IllegalStateException();
    }

    @TearDown
    public void end() throws Exception {
      engine.close();
      clean(dir);
    }
  }

  @Threads(4)
  @Benchmark
  public Reply submit(Clients c) {
    var r = c.engine.run("BUY B TCS 100 1");
    if (!r.ok()) throw new IllegalStateException();
    return r;
  }
}
