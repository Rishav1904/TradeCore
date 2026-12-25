# One writer, multiple producers

Engine uses a ThreadPoolExecutor with one platform worker, an ArrayBlockingQueue of 1,024 waiting tasks in the CLI and AbortPolicy. The capacity is injectable. A full queue or closed executor throws RejectedExecutionException synchronously. No WAL record exists for rejected admission. Retry with backoff and the same request ID if the outcome is uncertain.

```java
try (var e = Engine.memory()) {
    e.run("CREATE_USER A Student");
    e.run("DEPOSIT A 100");
    var first = e.submit("@a BUY A TCS 10 8");
    var second = e.submit("@b BUY A INFY 10 8");
    System.out.println(first.get());
    System.out.println(second.get());
}
```

Only one of those orders can reserve 80. A lock per symbol would let both read the same 100. The current design serializes that shared balance as well as book updates. A Future view exposes completion without exposing a runnable task. Its cancel method returns false. Use a separate CANCEL order command for business cancellation.

## Ordering and visibility

The executor orders the first task and queued tasks by admission, independent of producer clocks. Simultaneous callers cannot predict which wins. A new well-formed mutation receives a persisted sequence when processed. Reads observe the current sequence. Retries return their original reply. Bad syntax and conflicting IDs do not consume sequence numbers. Execution IDs increase separately because one command can trade many times.

Queue handoff publishes inputs to the worker. Future.get publishes the completed reply to the caller. Outputs contain immutable records, detached maps and immutable lists. No reader can see a half-posted ledger entry. Do not block the worker on a client callback or submit to it recursively from an injected clock.

## Shutdown and scaling

close shuts admission, waits for accepted work and closes the journal. Interrupted callers retain interrupt status. A fatal write or internal failure fails the current task and subsequent tasks until restart. Shutdown can wait for slow or stalled storage.

A future partitioned design could route each symbol to a separate writer. A user-level risk service would have to reserve cash across partitions before release to the matching workers. Use durable reservation IDs, ordered execution events, reconciliation and idempotent settlement. Routing by symbol alone breaks shared wallet safety. The current system deliberately has one writer.
