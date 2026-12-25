# Seven days to explain TradeCore independently

Rishav, begin with the matching example rather than the executor. Think of a price as a sorted key from DSA, an individual queue as an OS scheduling example and a fill as a DBMS transaction. Draw state changes on paper before stepping through them.

## Source reading order

All paths below start in src/main/java/com/tradecore.

| File | What to trace |
|---|---|
| model/Order.java | create sets identity, quantities and priority. fill adds turnover, amend keeps past executions, finish checks terminal transitions and average rounds only the displayed value. |
| orderbook/PriceLevel.java | replace subtracts old remaining units and adds the replacement. Look for the same ID being put again. |
| orderbook/OrderBook.java | side selects the tree. plan visits makers. replace updates the side total. record updates volume and last price. quote and depth return detached results. |
| engine/Exchange.java | apply checks receipts and sequences. dispatch routes operations. execute validates and commits a plan. owned enforces ownership. stop handles expiry and cancellation. replace keeps reservations and the active index aligned. post moves assets. portfolio marks positions. |
| engine/Account.java | wallet and holdings expose values. reserve changes commitments. move changes ownership. verify checks that commitments still fit. |
| validation/Rules.java and engine/Command.java | money parses a decimal, quantity checks range, cost multiplies. parse handles syntax and optional IDs. request creates a typed OrderRequest. |
| model records | User identifies an account. Wallet and Holding compute availability. Trade records a fill. Transaction records one user's two deltas. OrderResult packages the new version and fills. Portfolio, MarketData and EngineStatistics are query results. |
| concurrency/Engine.java | submit admits a task, run waits, process sequences storage and application, close drains. Pending provides a read-only waiting handle. |
| persistence/Journal.java | frame and record encode and check lengths and CRCs. append forces the input. snapshot writes a checkpoint, load validates it and scan checks the prefix and replays the tail. |
| Main.java and cli/Terminal.java | main selects the input stream. accept handles local commands, invokes Engine.run and sends Reply.data to print. |

## Trace one command

Type `SELL USER3 RELIANCE 103 15` after the eight setup commands in examples/session.txt. The CLI submits a line. The worker parses it, checks receipts, records sequence 9 with its timestamp and applies it. Exchange constructs ORD003 and checks 100 owned shares. OrderBook.plan finds ORD002, plans 15 units and stops. The worker settles, saves the result and completes the future. Only then does the terminal print it.

| After command | Bids from best to worst | Asks | Last | Volume |
|---|---|---|---|---|
| First BUY | 100 × 10 | Empty | None | 0 |
| Second BUY | 105 × 20, 100 × 10 | Empty | None | 0 |
| SELL 103 × 15 | 105 × 5, 100 × 10 | Empty | 105 | 15 |
| MODIFY ORD001 101 8 | 105 × 5, 101 × 8 | Empty | 105 | 15 |
| CANCEL ORD001 | 105 × 5 | Empty | 105 | 15 |
| MARKET_SELL 7 IOC | Empty | Empty | 105 | 20 |
| SELL 110 × 10 | Empty | 110 × 10 | 105 | 20 |
| MARKET_BUY 11 FOK | Empty | 110 × 10 | 105 | 20 |
| MARKET_BUY 4 FOK | Empty | 110 × 6 | 110 | 24 |

| Account at first fill | Cash before → after | Reserved cash before → after | Shares before → after |
|---|---|---|---|
| USER1 | 5,000 → 5,000 | 1,000 → 1,000 | 0 → 0 |
| USER2 | 5,000 → 3,425 | 2,100 → 525 | 0 → 15 |
| USER3 | 0 → 1,575 | 0 → 0 | 100 → 85 |

USER2 still has 2,900 free. The buyer had already committed the entire amount at 105. USER3 reserves 15 shares during execution and releases that commitment as the shares transfer. The after-state still has 10,000 cash and 100 shares.

## A second dry run with price improvement

Give A ₹100, give B ten shares and let B sell five at ₹8. A bids ₹10 for eight. Trace the maximum commitment separately from the actual cost.

| Point | A cash | A reserved | A free | A shares | B shares | B cash |
|---|---|---|---|---|---|---|
| Before bid | 100 | 0 | 100 | 0 | 10 | 0 |
| Internal reservation | 100 | 80 | 20 | 0 | 10 | 0 |
| After fill | 60 | 30 | 30 | 5 | 5 | 40 |
| After A cancels | 60 | 0 | 60 | 5 | 5 | 40 |

A releases ₹50 from its commitment and pays ₹40. The ₹10 difference becomes available. The internal reservation is visible to the debugger only. A queued BALANCE cannot run inside execute.

## IntelliJ lab

1. Open the root pom.xml as a Maven project. Select JDK 21 for the project and Maven runner. Import dependencies. Run SettlementTest.improvedPrice from the gutter first.
2. Set breakpoints in OrderBook.plan at the fill insertion and in Exchange.execute at the maker update. Inspect incoming.remaining(), maker.price(), q and plan.left(). Use Step Over to compare the old record with the replacement.
3. Break in Account.reserve and Account.move. Watch cash, reserved and positions. Distinguish reducing a commitment from spending money.
4. Debug Main with program argument examples/session.txt and VM option -Dtradecore.data=lab-day4. Use a fresh directory for each new script run. Switch to the tradecore-writer thread to see Engine.process. The main thread is waiting for a future.
5. Restart with the same VM option and no program arguments. Break in Journal.scan. Observe skip and count. For a full replay use a separate fresh run with automatic snapshots disabled and omit SAVE. Compare the recorded instants.
6. In ConcurrencyTest.saturation inspect the latches. Use a thread-only breakpoint if other threads must advance. Never infer admission order from the order of console prints.

## Daily practice

| Day | Read and run | Exercise and self-check |
|---|---|---|
| 1 | Order and CommandTest | Draw a ten-unit order after four fills and an amendment to three remaining. Explain why seven executed can mean FILLED. |
| 2 | PriceLevel, OrderBook and BookTest | Insert three equal bids, cancel the middle one, assert the first and third trade in that order. |
| 3 | Exchange.execute and TradingTest | Change the market cap from 53 to 54 in the two-level example. Predict IOC and FOK outcomes first. |
| 4 | Account and SettlementTest | Write a test summing ledger rows by trade ID. Check both deltas separately. |
| 5 | Engine and ConcurrencyTest | Make eight clients compete to withdraw the last ₹50. Explain why exactly one succeeds. |
| 6 | Journal and RestartTest | In a temporary directory, save a checkpoint, append an order, close and reopen. Compare IDs and recorded timestamps. |
| 7 | Workloads and INTERVIEW_GUIDE | Rehearse the two-minute pitch, run DEMO, then implement a read-only COUNT_LEVELS query and test that it leaves sequence unchanged. |

Before listing a metric on your resume, rerun its exact workload on your machine. Explain the distribution, what is timed, the warmup and why a short benchmark cannot predict exchange capacity.
