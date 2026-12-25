# Verification and project inventory

OpenJDK 21.0.13.1 on Linux, Maven 3.9.9. The standalone test and package lifecycles passed. The Unix wrapper was also tested with a populated Maven cache. Windows and macOS were not tested. First-time setup here required proxy-specific dependency provisioning. No proxy settings are bundled.

## JUnit 5 summary

| Test class | Run | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|
| TerminalTest | 11 | 0 | 0 | 0 |
| MoreRecoveryTest | 4 | 0 | 0 | 0 |
| BoundaryTest | 5 | 0 | 0 | 0 |
| CommandTest | 3 | 0 | 0 | 0 |
| SettlementTest | 3 | 0 | 0 | 0 |
| RulesTest | 10 | 0 | 0 | 0 |
| TradingTest | 41 | 0 | 0 | 0 |
| BookTest | 1 | 0 | 0 | 0 |
| InvariantTest | 1 | 0 | 0 | 0 |
| ConcurrencyTest | 9 | 0 | 0 | 0 |
| RestartTest | 6 | 0 | 0 | 0 |
| SmokeTest | 1 | 0 | 0 | 0 |
| **Total** | **95** | **0** | **0** | **0** |

## Packaged CLI checks

- DEMO followed by STATS left an empty session unchanged.
- examples/session.txt and a second JVM returned USER2 cash 2900.00, 20 shares and no reservations. One ask for six at 110 remained.
- Separate manual case with 100000.00 cash, ten bid at 2500 and five sold at 2490 executed at 2500. Cash was 87500.00. Reservation moved from 12500.00 to 38250.00 on MODIFY to 2550 × 15 remaining, then to zero on CANCEL.
- The benchmark Maven build produced a launcher listing ten workloads. The two lookup modes share one method.

## Archive files

- `.gitignore`
- `.mvn/wrapper/maven-wrapper.properties`
- `LICENSE`
- `README.md`
- `benchmarks/Workloads.java`
- `benchmarks/pom.xml`
- `benchmarks/results.json`
- `docs/ARCHITECTURE.md`
- `docs/BENCHMARKS.md`
- `docs/COMPLEXITY_ANALYSIS.md`
- `docs/CONCURRENCY.md`
- `docs/DATA_STRUCTURES.md`
- `docs/INTERVIEW_GUIDE.md`
- `docs/LEARNING_GUIDE.md`
- `docs/MATCHING_ALGORITHM.md`
- `docs/PERSISTENCE.md`
- `docs/VERIFICATION.md`
- `examples/session.txt`
- `mvnw`
- `mvnw.cmd`
- `pom.xml`
- `src/main/java/com/tradecore/Main.java`
- `src/main/java/com/tradecore/cli/Terminal.java`
- `src/main/java/com/tradecore/concurrency/Engine.java`
- `src/main/java/com/tradecore/engine/Account.java`
- `src/main/java/com/tradecore/engine/Command.java`
- `src/main/java/com/tradecore/engine/Exchange.java`
- `src/main/java/com/tradecore/engine/Reply.java`
- `src/main/java/com/tradecore/model/EngineStatistics.java`
- `src/main/java/com/tradecore/model/Holding.java`
- `src/main/java/com/tradecore/model/MarketData.java`
- `src/main/java/com/tradecore/model/Order.java`
- `src/main/java/com/tradecore/model/OrderRequest.java`
- `src/main/java/com/tradecore/model/OrderResult.java`
- `src/main/java/com/tradecore/model/OrderSide.java`
- `src/main/java/com/tradecore/model/OrderStatus.java`
- `src/main/java/com/tradecore/model/OrderType.java`
- `src/main/java/com/tradecore/model/Portfolio.java`
- `src/main/java/com/tradecore/model/TimeInForce.java`
- `src/main/java/com/tradecore/model/Trade.java`
- `src/main/java/com/tradecore/model/Transaction.java`
- `src/main/java/com/tradecore/model/User.java`
- `src/main/java/com/tradecore/model/Wallet.java`
- `src/main/java/com/tradecore/orderbook/OrderBook.java`
- `src/main/java/com/tradecore/orderbook/PriceLevel.java`
- `src/main/java/com/tradecore/persistence/Journal.java`
- `src/main/java/com/tradecore/validation/Rules.java`
- `src/test/java/com/tradecore/BookTest.java`
- `src/test/java/com/tradecore/BoundaryTest.java`
- `src/test/java/com/tradecore/CommandTest.java`
- `src/test/java/com/tradecore/ConcurrencyTest.java`
- `src/test/java/com/tradecore/InvariantTest.java`
- `src/test/java/com/tradecore/MoreRecoveryTest.java`
- `src/test/java/com/tradecore/RestartTest.java`
- `src/test/java/com/tradecore/RulesTest.java`
- `src/test/java/com/tradecore/SettlementTest.java`
- `src/test/java/com/tradecore/SmokeTest.java`
- `src/test/java/com/tradecore/TerminalTest.java`
- `src/test/java/com/tradecore/TradingTest.java`
- `target/tradecore.jar`
