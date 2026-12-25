# Architecture and boundaries

TradeCore is a single-process continuous double auction. It starts with five symbols and an open session. One instance owns a trusted data directory. Each submitted command is a unit of work. There is no network listener, broker connection or payment system.

| Layer | Entry point | Responsibility |
|---|---|---|
| Application | Main.main | Select console or file, open resources, terminate on EOF or EXIT |
| Presentation | Terminal.accept | Local HELP and DEMO, text formatting |
| Coordination | Engine.submit, process | Admission, parsing, clock, journal and checkpoints |
| Domain | Exchange.apply, dispatch | Session, ownership, accounts, IDs and receipts |
| Auction | OrderBook.plan, PriceLevel.replace | Price order, FIFO, proposed fills and totals |
| Accounting | Exchange.execute, post, Account | Reserve assets and settle both sides |
| Storage | Journal.append, snapshot, recover | Forced writes and deterministic reconstruction |

```mermaid
sequenceDiagram
 participant Client
 participant Engine
 participant Journal
 participant Exchange
 participant Book
 Client->>Engine: submit line
 Engine->>Exchange: previous request
 alt New mutation
 Engine->>Journal: append and force
 Engine->>Exchange: apply at recorded instant
 Exchange->>Book: plan compatible fills
 Book-->>Exchange: makers and quantities
 Exchange->>Exchange: settle and store receipt
 Exchange-->>Engine: immutable reply
 else Retry
 Exchange-->>Engine: previous result or conflict
 end
 Engine-->>Client: complete Future
```

## State ownership

Use Engine as the public concurrent entry point. Exchange and OrderBook expose low-level operations for teaching, replay and benchmarks. They require exclusive ownership. Never operate on an Engine's Journal yourself. The CLI creates a new memory engine for DEMO, so the live session and request IDs are untouched.

The history map has the latest immutable version of each order. Active lookup and the queue reference the live version. Trade history and account movements append independently. The WAL provides command history, including amendments. The order query returns current state rather than a revision list.

## Scope of consistency

A reader runs on the same writer as a mutator. Each reply describes one point in the command stream. Two separate reads can have a command between them. A domain rejection may advance the sequence, create a rejected order or store a receipt. It never posts a trade. Unexpected failures poison the writer and require recovery. A later process reconstructs a complete command from its durable input.

The simulation trusts the operator. Entering another user's ID is possible. IDs enforce ownership relationships inside commands and do not authenticate a person. ALLOCATE and REGISTER_SYMBOL are administrative simulation commands available to the local operator.
