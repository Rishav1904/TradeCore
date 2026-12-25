# TradeCore – Stock Exchange Order Matching Engine

[![Java 21 build and JUnit tests](https://github.com/Rishav1904/TradeCore/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Rishav1904/TradeCore/actions/workflows/ci.yml)
[![Open in GitHub Codespaces](https://github.com/codespaces/badge.svg)](https://codespaces.new/Rishav1904/TradeCore)

[Download a release](https://github.com/Rishav1904/TradeCore/releases/latest) · [Architecture](#architecture) · [Matching rules](docs/MATCHING_ALGORITHM.md) · [Benchmark results](#verification)

A Java 21 command-line simulator for price-time matching, asset reservations and crash recovery. All money and shares are simulated. No external services, trading APIs or application dependencies are required.

**The problem** is to match orders fairly while preventing two concurrent commands from spending the same assets, even across different symbols. TradeCore orders all state changes through one bounded queue, plans fills against a price ladder and records the input for replay.

## Try it in your browser

Open **Codespaces** above and create a workspace on `main`. Setup runs the Java 21 test suite and packages the CLI. After setup finishes, run this in the integrated terminal.

```sh
printf 'DEMO\nEXIT\n' | java -Dtradecore.data="$(mktemp -d)" -jar target/tradecore.jar
```

For an interactive session, run `java -jar target/tradecore.jar` and enter `HELP`. Stop the Codespace when finished to conserve your usage allowance.

## Quick start

Use a JDK 21 installation. Build with Maven 3.9 or the included wrapper. The first build requires access to Maven Central. The packaged application runs offline.

```sh
mvn clean test
mvn clean package
java -jar target/tradecore.jar
```

Type `DEMO` for an isolated walkthrough, `HELP` for syntax and `EXIT` to drain and close. The package step creates the CLI JAR in `target/`. Git ignores generated artifacts.

Use `./mvnw clean package` on macOS/Linux or `.\mvnw.cmd clean package` on Windows if Maven is absent. If necessary run `chmod +x mvnw`. In IntelliJ open the root pom.xml, select JDK 21, reload Maven and run com.tradecore.Main with the project root as working directory.

To keep a demonstration on disk, pick a **fresh** data directory for the first command. The script references the order IDs of an empty exchange. Reopen the same directory with the second command.

```sh
java -Dtradecore.data=lab-session -jar target/tradecore.jar examples/session.txt
java -Dtradecore.data=lab-session -jar target/tradecore.jar
```

The default directory is data. Use `-Dtradecore.snapshot=500` before `-jar` to checkpoint every 500 mutations. The default is 1,000. Zero disables automatic checkpoints. Use only trusted local data directories.

## Trading session

```text
CREATE_USER USER1 Rishav
CREATE_USER USER2 Rahul
CREATE_USER USER3 Mira
DEPOSIT USER1 5000
DEPOSIT USER2 5000
ALLOCATE USER3 RELIANCE 100
BUY USER1 RELIANCE 100 10
BUY USER2 RELIANCE 105 20
SELL USER3 RELIANCE 103 15
ORDER ORD002
BOOK RELIANCE
```

Selected output from the example, with timestamps omitted where applicable.

```text
[9] OK ORDER
ORD002 PARTIALLY_FILLED USER2 RELIANCE BUY LIMIT @ 105.00 GTC  original=20 executed=15 remaining=5 avg=105.00
[9] OK BOOK
             BID            QTY |              ASK            QTY
          105.00              5 |
          100.00             10 |
```

At the resting price of 105, the buyer pays 1,575 and keeps 525 reserved. The lower bid remains unchanged.

## Commands

Commands and IDs for users, orders and symbols are case insensitive. A line starting with # is a comment. Prefix a mutation with a global case-sensitive request ID, for example `@d1 DEPOSIT USER1 100`. Retry the same normalized payload to obtain the original reply. Reusing the key with different arguments fails.

| Action | Syntax |
|---|---|
| Setup | `CREATE_USER user name` · `REGISTER_SYMBOL symbol` · `SYMBOLS` |
| Simulated funding | `DEPOSIT user amount` · `WITHDRAW user amount` · `ALLOCATE user symbol qty` |
| Account | `BALANCE user` · `HOLDINGS user` · `PORTFOLIO user` |
| Limit | `BUY user symbol price qty [tif]` · `SELL user symbol price qty [tif]` |
| Market | `MARKET_BUY user symbol qty maxSpend [tif]` · `MARKET_SELL user symbol qty [tif]` |
| Manage | `CANCEL user orderId` · `MODIFY user orderId price newRemaining` |
| Inspect | `ORDER orderId` · `ORDERS user` · `OPEN_ORDERS user` · `COMPLETED_ORDERS user` |
| Book | `BOOK symbol` · `DEPTH symbol levels` · `QUOTE symbol` |
| Audit | `TRADES symbol` · `HISTORY user` for trades · `LEDGER user` for signed movements |
| Session | `OPEN_MARKET` · `CLOSE_MARKET` · `SAVE` · `STATS` · `DEMO` · `HELP` · `EXIT` |

RELIANCE, TCS, INFY, HDFCBANK and WIPRO are initially available. Use positive whole shares and INR prices with a ₹0.01 tick. Only displayed averages round, using HALF_UP. No short selling. Limit orders default to GTC. IOC cancels leftovers, FOK requires complete execution and DAY expires on explicit close. Market orders support IOC (default) or FOK. Self-trade prevention stops at the first own maker and cancels the incoming remainder. A self-crossing amendment fails. Only same-price reductions and no-ops retain priority.

## Architecture

For a new order, one writer records the command before changing the book. Concurrent callers share the same queue, so two commands cannot spend the same funds simultaneously.

```mermaid
flowchart TD
  A["Terminal or script"] --> Q["Bounded command queue"]
  B["Java clients"] --> Q
  Q --> W["Single writer"]
  W -->|"New mutation"| J["Append and force journal"]
  J -->|"After durable write"| E["Apply command"]
  E --> P["Plan fills by price and FIFO"]
  P --> S["Settle trades and reserve resting balance"]
  S --> R["Return receipt"]
```

[Follow a command through the engine](docs/ARCHITECTURE.md) · [See how replay works](docs/PERSISTENCE.md)

```mermaid
classDiagram
  Engine --> Journal
  Engine --> Exchange
  Exchange "1" *-- "*" Account
  Exchange "1" *-- "*" OrderBook
  OrderBook "1" *-- "*" PriceLevel
  PriceLevel --> Order
  Exchange --> Trade
  Exchange --> Transaction
  Account --> Holding
  Account --> Wallet
```

## Order lifecycle and workflow

```mermaid
stateDiagram-v2
  [*] --> NEW
  NEW --> REJECTED
  NEW --> OPEN
  NEW --> FILLED
  NEW --> PARTIALLY_FILLED
  NEW --> CANCELLED
  OPEN --> PARTIALLY_FILLED
  OPEN --> FILLED
  OPEN --> CANCELLED
  OPEN --> EXPIRED
  PARTIALLY_FILLED --> FILLED
  PARTIALLY_FILLED --> CANCELLED
  PARTIALLY_FILLED --> EXPIRED
```

1. Parse the mutation, check its receipt and force a timestamped WAL frame.
2. Validate ownership, session and buying power. Traverse compatible resting orders in price-time order. Discard an incomplete FOK plan.
3. Reserve assets and settle each fill at the maker price with linked, opposite cash and share movements. Rest or cancel any remainder.
4. Complete the immutable reply after any scheduled snapshot. On restart validate the log, restore a usable checkpoint and replay the suffix.

## Engineering trade-offs

| Operation | Main structure | Cost within a book |
|---|---|---|
| Find order by ID | HashMap | Expected O(1) |
| Best price | TreeMap | O(log P) |
| Enter or cancel | TreeMap and FIFO LinkedHashMap | O(log P) including price lookup |
| Top d prices | Ordered traversal | O(log P + d) |
| Fill F makers | Read-only plan then indexed updates | O((F + 1) log(P + 1)) for book work |

P counts price levels. [Full complexity](docs/COMPLEXITY_ANALYSIS.md) includes accounts, symbols and history. Java records, BigDecimal, the concurrency API and NIO cover runtime needs. JUnit 5 and JMH are development dependencies.

## Verification

![JMH lookup throughput and median latency across three book sizes](docs/lookup.svg)

The verified build passed 95 tests with zero failures, errors or skips. The suite exercises matching, ownership, settlement, queue saturation, concurrent clients, recovery after a forced JVM halt, corruption handling and a seeded 400-command invariant check. Run `mvn -Dtest=InvariantTest test` for the replay comparison.

JMH measured a **0.607 µs median** for one repeated in-memory order lookup with 100,000 seeded bids. The measurement includes parsing and reply construction. It does not estimate matching capacity. See [method, all workloads and uncertainty](docs/BENCHMARKS.md).

```sh
mvn -f benchmarks/pom.xml clean package
java -jar benchmarks/target/bench.jar -prof gc
```

## Limits and next steps

One writer simplifies financial consistency and limits parallel throughput. Checkpoints pause processing, retained histories grow, and recovery scans the full log. There is no authentication, replication, live feed, custody, fees or automatic exchange calendar. Educational use only. Potential improvements include segmented log retention, indexed histories and partitioned matching with a shared reservation authority.

[Learning plan](docs/LEARNING_GUIDE.md) · [72 interview questions](docs/INTERVIEW_GUIDE.md) · [Architecture](docs/ARCHITECTURE.md) · [Collections](docs/DATA_STRUCTURES.md) · [Matching](docs/MATCHING_ALGORITHM.md) · [Concurrency](docs/CONCURRENCY.md) · [Recovery](docs/PERSISTENCE.md)


[Verified checks and complete file inventory](docs/VERIFICATION.md)
