# TradeCore interview guide

## 30 seconds

“I built a Java 21 exchange simulator that matches buy and sell orders by price and arrival order. The challenging part was keeping cash, holdings and open orders consistent when several clients submit at once. I used one writer, exact decimal accounting and a replayable command log. I can demonstrate a partial fill and restart it from the terminal.”

## 60 seconds

“Imagine a user with ₹100 placing two ₹80 orders on different stocks at the same time. A separate lock per stock could approve both. TradeCore uses a bounded queue and one state owner so the second command sees the first reservation. Each stock has two sorted price maps with FIFO queues at each price. An incoming order first plans its fills, which means a fill-or-kill request can be cancelled before any cash moves. On execution, paired ledger rows move cash and shares. The command and its timestamp go to a forced write-ahead log before execution. I tested restart, duplicate requests, simultaneous withdrawals and conservation of assets after randomized commands.”

## Two-minute technical walkthrough

“Start with the book. A buyer bids ₹100 for ten shares, another bids ₹105 for twenty, and a seller asks ₹103 for fifteen. The best bid is ₹105. The seller accepts any price at or above ₹103, so the resting buyer sets the price. Fifteen shares move for ₹1,575. The buyer keeps ₹525 reserved for the remaining five. The first buyer keeps the original queue position.

OrderBook.plan walks sorted levels and insertion-ordered maker IDs. LinkedHashMap lets me replace a partially filled maker without losing position. Active lookup is expected constant time, but cancellation also finds the price in a balanced tree. For protected market buys, the planner computes the affordable quantity at each ask. The single worker prevents the plan from becoming stale. Execution posts opposite cash and share deltas and updates both immutable order versions.

For recovery I store the input command, sequence and time. A valid snapshot restores the maps and histories. The full WAL is still checked and later commands replay in order. An incomplete tail can be removed. A complete corrupted record stops startup. A client that lost a reply can retry with the same request ID.

I tested the awkward cases by forcing the queue full with a controlled clock, terminating a child JVM and comparing replay with live state. The design favors a clear correctness argument. Scaling would require a cross-symbol reservation protocol and bounded historical storage.”

## Board and live demonstration

1. Draw Terminal → Engine → Journal → Exchange → OrderBook and Account. Explain that the durable input precedes execution. Walk through [architecture](ARCHITECTURE.md) and [concurrency](CONCURRENCY.md).
2. Draw NEW → OPEN → PARTIALLY_FILLED → FILLED. Add cancellation from a live state, DAY expiration and rejection before acceptance. Immediate fills can skip OPEN.
3. Run DEMO and pause at ORD002. Ask which price applies before showing the execution. Use the [matching dry runs](MATCHING_ALGORITHM.md).
4. Explain [collection choices](DATA_STRUCTURES.md) and [actual costs](COMPLEXITY_ANALYSIS.md). Mention the cost of a receipt and a checkpoint.
5. Run the script in a fresh directory, restart, and show BALANCE USER2, HOLDINGS USER2 and LEDGER USER2. Connect the observed 20 shares to the two fills.
6. Open TerminalTest.abruptExit and explain [recovery](PERSISTENCE.md). Finish with [benchmark limits](BENCHMARKS.md). Discuss only measurements you can reproduce.

## Technical questions and answers

### 1. Why choose Java?

Java 21 supplies sorted collections, exact decimals, immutable records, futures and NIO channels in one runtime. The application has no runtime dependencies.

### 2. Why records?

An Order is a value at a particular instant. Returning a new version from fill lets an earlier receipt keep the version that was originally acknowledged.

### 3. Are records deeply immutable?

Only their fields are final. OrderResult copies its trade list and the elements are immutable Trade records. Account returns a detached holdings map.

### 4. Where is encapsulation used?

Account is package-private and its cash and positions are private. The supported Engine API accepts commands and returns values instead of exposing the live account.

### 5. Why use enums?

The compiler checks switch cases for known policies. Command.request rejects unknown policies before constructing a usable order request.

### 6. Why use BigDecimal instead of double?

Decimal inputs like 0.10 can be represented exactly. Rules.money parses text directly and Rules.cost multiplies it by whole units. Binary rounding cannot leak into reservations.

### 7. How do equals and compareTo differ for BigDecimal?

1.0 and 1.00 compare as zero but equals sees different scales. The price trees use comparison and valid prices normalize to scale two.

### 8. Where does rounding occur?

Order.average uses HALF_UP to two places for display. Trade values and wallet postings use exact products. Budget division takes whole units only.

### 9. What protects against overflow?

Quantity parsing rejects values outside signed long. Supply, total book size and amended targets are checked before commit. Math.addExact protects internal updates. Volume uses BigInteger.

### 10. Why inject Clock?

Tests can use a fixed time. The writer samples it only for new mutations. Replay uses the instant in the log even when the current clock differs.

### 11. Why TreeMap over HashMap for prices?

A HashMap makes an arbitrary price easy to find but finding the best would require scanning or another index. TreeMap maintains an ordered price ladder.

### 12. Why TreeMap over PriorityQueue?

A heap offers fast best-price access. Its iterator does not provide sorted depth and arbitrary removal needs an index or scan. TreeMap supports lookup and ordered traversal together.

### 13. How does TreeMap work internally?

It uses a red-black binary search tree. Comparison directs each search left or right. Insertions and deletions can rotate and recolor nodes to preserve height bounds.

### 14. What is a red-black tree?

It is a balanced search tree with color constraints. Red nodes have black children, paths to null leaves have equal black height and the root is black. Height grows logarithmically.

### 15. Why separate buy and sell books?

Buys prefer higher prices and sells prefer lower prices. Reversing only the bid comparator lets plan traverse either opposing map best first.

### 16. How is FIFO guaranteed?

One worker processes commands in admission order. Each PriceLevel inserts into a LinkedHashMap in that order. Replacing a value at the same key keeps its position.

### 17. What happens if timestamps tie?

Priority follows admission and insertion order. The priority field records the sequence responsible for the current position. Wall-clock time is descriptive.

### 18. How does cancellation work?

Exchange.owned checks the active hash index and owner. stop releases the remaining reservation. replace removes the FIFO entry and deletes the price key when empty.

### 19. Is cancellation constant time?

Only ID lookup and removal inside a located FIFO are expected constant time. Tree lookup and deletion take logarithmic time, with account and symbol lookups too.

### 20. How do you calculate depth?

OrderBook.depth copies up to d sorted price levels per side and uses cached quantities. It never scans every individual order at a price.

### 21. What would a linked list change?

A custom doubly linked list with ID-to-node pointers also permits constant-time unlinking. LinkedHashMap avoids implementing and testing pointer manipulation.

### 22. What is a crossing order?

A buy can take an ask at or below its limit. A sell can take a bid at or above its limit. Equality is executable.

### 23. Whose price wins?

The maker's price. A sell limit of 103 hitting a resting bid of 105 executes at 105. The seller's limit is the lowest acceptable price.

### 24. How does partial execution work?

Order.fill increases executed quantity and turnover, decreases remaining and returns a new order. A partially filled maker keeps its FIFO position and reserves only its remainder.

### 25. How does a sweep work?

OrderBook.plan visits eligible makers in price-time order, decreasing left for each planned quantity. Exchange.execute commits the sequence and creates one trade per maker.

### 26. What is the difference between IOC and FOK?

IOC keeps immediate fills and cancels any remainder. FOK requires the whole plan to succeed before posting a single fill.

### 27. Why is FOK atomic?

Planning is read-only and the single worker prevents changes between validation and execution. A nonzero plan.left returns a cancelled order with an empty trade list.

### 28. How are self trades prevented?

At the first own maker plan stops. Normal orders cancel the remaining aggressor quantity. FOK cancels everything. A self-crossing amendment fails before removal.

### 29. Can a market order rest?

No. Command.request permits only IOC and FOK for market orders. Only eligible limit remainders enter the book.

### 30. How do you protect a market buyer?

Start with min(cap, available cash). At each ask divide the unused budget by price, take the whole affordable units and subtract the exact fill cost.

### 31. How do DAY orders expire?

CLOSE_MARKET visits a copy of active orders and calls stop with EXPIRED for DAY. GTC survives. This simulator uses an explicit session command.

### 32. Which amendments lose priority?

An increase in remaining quantity or any price change gives a new priority sequence. A same-price reduction or no-op updates the existing entry in place.

### 33. Does MODIFY rewrite history?

Original quantity, creation sequence, previous executions and turnover survive. The new effective target equals executed so far plus the requested remaining units.

### 34. How can an amendment fail safely?

Exchange.execute adds back the original reservation only in the validation calculation. The live order is removed only after risk, counter and self-trade checks pass.

### 35. How do you prove the book stays uncrossed?

Processing consumes every eligible opposing maker or reaches a worse price. A self-blocked or budget-limited remainder is cancelled. Thus a resting remainder cannot cross the opposite best.

### 36. What is the difference between total and available money?

The wallet total includes cash committed to open bids. Available equals total minus reserved. A withdrawal must fit the available amount.

### 37. How do you prevent short selling?

The seller needs the full requested quantity free before acceptance. Existing open asks reserve their remaining shares. Allocation is an explicit simulated issuance.

### 38. Explain price improvement.

A limit buyer of five units at 12 reserves 60. A fill at 10 releases that reservation and debits 50. The difference of 10 is available again.

### 39. How are trade movements paired?

Exchange.post appends a buyer row with negative cash and positive shares and a seller row with opposite deltas. Both reference the same trade ID and command sequence.

### 40. How do you reconcile the ledger?

Sum cash and shares by trade ID to zero. Sum all user rows from initial zero to rebuild totals. Reservations are derived separately from active orders.

### 41. Which operations change total wealth in units?

DEPOSIT and WITHDRAW change system cash. ALLOCATE increases share supply. Trades redistribute both. A price mark changes portfolio valuation without moving cash.

### 42. How is a portfolio valued?

Use total cash plus all owned units times their last trade price, including reserved units. Symbols without trades appear in the unpriced list and are excluded from the marked sum.

### 43. Which ACID properties are present?

A single command has isolated execution, validated financial invariants and WAL-based recovery. Atomic visibility relies on writer confinement and fail-stop recovery. Durability depends on successful force and storage. There are no general multi-command transactions.

### 44. What happens to a rejected order?

A valid request reaching execution can get a REJECTED history entry, for example insufficient funds. Malformed input or an unknown account can fail earlier without creating an order.

### 45. Why use a single writer?

Matching spans two accounts, reservations, a book and history. Serializing them gives one total order and avoids lock ordering across those resources.

### 46. Does single-threaded matching prevent concurrent clients?

No. Producers concurrently submit work and receive futures. The worker executes one command at a time. Concurrency exists at admission.

### 47. Why use BlockingQueue?

ArrayBlockingQueue bounds memory for pending tasks and lets an idle executor sleep. The executor uses nonblocking admission with a rejection policy for overload.

### 48. What happens when the queue fills?

AbortPolicy throws RejectedExecutionException before logging. A caller can retry later. Already admitted commands keep their order.

### 49. How do you prevent race conditions?

Only the worker accesses mutable engine state after recovery. A queued read observes a completed command boundary. Future.get publishes the result to the calling thread.

### 50. How do you prevent double spending across symbols?

All symbols consult the same Account on the same writer. A successful reservation reduces the next command's available cash even on another book.

### 51. Why avoid a ConcurrentHashMap for balances?

Thread-safe map operations cannot make a compound check, reserve, fill and ledger posting atomic across several maps.

### 52. How do synchronized and ReentrantLock differ?

A synchronized block releases its monitor automatically. ReentrantLock supports tryLock, timed acquisition and conditions, and needs unlock in finally. Neither replaces transaction design.

### 53. What is deadlock?

Two tasks can each hold a resource the other needs indefinitely. A single state owner avoids nested account locks. Blocking the writer on work queued to itself would still deadlock.

### 54. Can clients cancel a submitted Future?

Engine.Pending returns false from cancel. Abandoning a wait cannot undo accepted work. A business CANCEL is another ordered command.

### 55. How does shutdown work?

Engine.close rejects new work, awaits the worker draining accepted tasks and closes the journal. A failed writer returns failures for later tasks. Storage stalls can delay exit.

### 56. What if two clients reuse the same request ID?

The first processed payload owns the global key. An identical normalized payload gets the saved Reply. A different payload gets a conflict without a second mutation.

### 57. Why log before applying?

After a crash a complete durable command can reconstruct all its effects. Logging after a success response could lose an acknowledged transaction.

### 58. How do you avoid duplicate trades during recovery?

Journal.scan verifies consecutive sequences, skips the prefix already in the checkpoint and applies each tail frame once. Stored or rebuilt receipts cover client retries.

### 59. What happens if the disk write fails?

No success is returned. Engine records the fatal failure and refuses further processing. Restart and retry with the original ID because some bytes may already have reached storage.

### 60. What are the actual durability guarantees?

Normal CLI mutations call FileChannel.force(true) before acknowledgement. Hardware, the OS and directory metadata behavior still matter. There is no replication or guarantee against disk loss.

### 61. How do you detect corruption?

Check frame magic, length, inverted length, CRC32C and consecutive sequence. A checkpoint includes a rolling prefix checksum. Corrupted complete records stop recovery.

### 62. How is a torn final write handled?

If EOF interrupts a frame after a valid prefix, truncate to its start and force. A checkpoint claiming later data blocks this fallback. A complete bad checksum fails.

### 63. What if the snapshot is damaged?

Journal.load rejects invalid frames or unreadable state and falls back to the full WAL. A valid snapshot with a conflicting log prefix stops startup to avoid joining different histories.

### 64. Why does replay preserve FIFO?

It uses the same ordered commands and deterministic insertion rules. Snapshot serialization also preserves LinkedHashMap encounter order. Maker selection never depends on hash iteration.

### 65. Why can snapshots still be expensive?

Serialization copies histories and receipts and pauses the writer. Recovery still checks log bytes before the checkpoint. There is no log rotation.

### 66. How did you test concurrency without sleeps?

ConcurrencyTest releases producers with a latch. The saturation test injects a blocking Clock so the worker cannot drain the one-slot queue before the rejection assertion.

### 67. What does the randomized test establish?

InvariantTest fixes a seed, checks balances, reservations, order arithmetic, trade identities, depth and conservation after each operation, then compares a full replay. Sampling paths cannot prove all inputs.

### 68. How would you scale by symbol?

Route each symbol to one ordered partition. Reserve funds through a shared account authority before dispatch, with idempotent settlement and compensation for unused amounts.

### 69. How would you handle millions of orders?

Start with heap and latency profiles. Archive inactive history, build bounded receipt retention with explicit semantics, use segmented journals and evaluate integer ticks with checked multiplication.

### 70. How do you interpret JMH results?

Lookup times include parsing and reply construction. Single-shot mutation samples have wide variance. Compare the same sizes and modes, report uncertainty and remeasure on dedicated hardware.

### 71. What are the main limitations?

One worker, synchronous disk I/O, unbounded history, trusted local files and manual sessions. No authentication, exchange connectivity, real custody, fees, high availability or regulatory controls.

### 72. What was the hardest engineering trade-off?

Preflight scans and stores proposed fills before settlement. That costs O(F) extra memory but lets FOK, protected buys and failed amendments share a clear validation boundary.
