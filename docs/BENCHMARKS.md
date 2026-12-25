# JMH measurements

The raw [JMH rows](../benchmarks/results.json) combine the main run with a repeat of the six submission cases after tightening Future encapsulation. All scores below come from those rows. The Java benchmark has its own Maven build. It includes application sources and keeps JMH out of the CLI JAR.

```sh
mvn -f benchmarks/pom.xml clean package
java -jar benchmarks/target/bench.jar -l
java -jar benchmarks/target/bench.jar -foe true -prof gc -rf json -rff local-results.json
```

To reproduce a single case use `java -jar benchmarks/target/bench.jar Workloads.exact -p size=10000 -prof gc`. Keep mutation cases in single-shot mode with the configured iteration counts because their fixtures evolve. The measurement run used JMH Main with the equivalent compiled classes and dependencies on the classpath. The separate shaded launcher was also built and checked.

## Environment and workload

- Shared Linux x86_64 sandbox reporting Intel Xeon Platinum 8573C and approximately 9.7 GiB visible memory. CPU scheduling, storage hardware, host contention and physical flush behavior were uncontrolled.
- OpenJDK 21.0.13.1, JMH 1.37, one fork, -Xms256m -Xmx1g, GC profiler. Build and test work overlapped some measurements.
- Seed one funded buyer and one allocated seller, then N two-unit bids cycling across 50 prices from 100 to 149. The lookup repeatedly targets ORD100. The core cases include command parsing and dispatch without the queue or WAL.
- One shot per iteration, five warmups and fifteen measurements for mutations, checkpoint and replay. Exact consumes a two-unit bid. Partial posts a one-unit sell against a large bid. Multi consumes three distinct best prices seeded before the iteration. Cancel removes sequential IDs. Modify reprices to 90. Setup and directory cleanup are outside timing.
- Four producers each submit one bid per submission iteration and wait for a reply. The durable case forces the log on every mutation. Automatic checkpoints are disabled. Snapshot includes serialization, force and rename. Replay validates and rebuilds the complete log without a snapshot. Filesystem caching is possible.
- Lookup uses three one-second warmups and five one-second measurements for each of throughput and sampled latency. Bytes per operation estimate allocations from the GC profiler, including possible harness or setup overhead. They do not measure retained heap.

## Lookup

| Initial orders | Operations/s | Mean µs | P50 µs | P95 µs | P99 µs | Allocated B/op in throughput run |
|---:|---:|---:|---:|---:|---:|---:|
| 1000 | 788523 | 2.729 | 0.659 | 1.268 | 13.931 | 2160 |
| 10000 | 1312577 | 2.796 | 0.589 | 1.238 | 6.992 | 2232 |
| 100000 | 1358355 | 3.686 | 0.607 | 0.931 | 9.319 | 2160 |

## Single-shot means

All times below are microseconds per operation. Error is the JMH reported confidence half-width. With only fifteen measurements, tails are unstable. The four-thread scores aggregate thread observations. These timings do not establish sustained throughput or a ranking of durability modes.

| Workload | Initial orders | Mean µs | ± error µs | Median µs | Allocated B/op |
|---|---:|---:|---:|---:|---:|
| cancel | 1000 | 179.19 | 142.08 | 110.36 | 9768 |
| cancel | 10000 | 57.12 | 50.82 | 36.28 | 9664 |
| cancel | 100000 | 103.15 | 119.91 | 60.37 | 9599 |
| exact | 1000 | 415.62 | 911.94 | 137.98 | 14212 |
| exact | 10000 | 76.57 | 33.60 | 72.08 | 14164 |
| exact | 100000 | 314.77 | 501.30 | 122.94 | 13898 |
| insert | 1000 | 118.93 | 100.11 | 94.84 | 13243 |
| insert | 10000 | 71.05 | 59.74 | 55.37 | 13016 |
| insert | 100000 | 19.55 | 8.33 | 17.35 | 12676 |
| modify | 1000 | 107.02 | 48.33 | 85.59 | 12778 |
| modify | 10000 | 85.16 | 35.89 | 71.72 | 12618 |
| modify | 100000 | 99.28 | 61.89 | 87.92 | 12313 |
| multi | 1000 | 105.75 | 91.09 | 77.60 | 37497 |
| multi | 10000 | 102.15 | 23.56 | 99.25 | 37337 |
| multi | 100000 | 232.53 | 106.55 | 197.07 | 36059 |
| partial | 1000 | 115.90 | 43.12 | 108.01 | 21045 |
| partial | 10000 | 79.85 | 49.58 | 56.04 | 21000 |
| partial | 100000 | 94.08 | 62.86 | 73.50 | 20527 |
| replay | 1000 | 38230.77 | 19097.01 | 34220.62 | 6722997 |
| replay | 10000 | 108243.71 | 21692.71 | 100282.26 | 64424671 |
| replay | 100000 | 838818.68 | 103021.91 | 857366.84 | 645072411 |
| snapshot | 1000 | 4830.33 | 1129.86 | 4667.81 | 1343005 |
| snapshot | 10000 | 53192.34 | 41840.02 | 41502.64 | 11547375 |
| snapshot | 100000 | 620205.83 | 244484.88 | 540629.80 | 133622021 |
| submit memory | 1000 | 500.68 | 535.51 | 308.89 | 9511 |
| submit memory | 10000 | 543.36 | 973.04 | 294.63 | 9222 |
| submit memory | 100000 | 568.49 | 719.84 | 329.14 | 8895 |
| submit forced WAL | 1000 | 991.23 | 1183.22 | 474.44 | 9802 |
| submit forced WAL | 10000 | 570.32 | 498.48 | 389.09 | 9448 |
| submit forced WAL | 100000 | 323.41 | 327.66 | 132.23 | 9127 |

Larger fixtures can warm more code before timing. The figures are sensitive to JIT, GC, competing work and scheduler delays. Some queue comparisons even reverse the expected ordering. Re-run on dedicated hardware with several forks before using any metric as a capacity claim. A lookup is a read and cannot be quoted as orders matched per second.
