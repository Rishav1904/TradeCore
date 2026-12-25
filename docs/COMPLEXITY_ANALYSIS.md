# Cost model

Let P be price levels per side, N active orders, H historical orders, U users, S symbols, K a user's holding symbols, F fills, T trades, L ledger entries, R request IDs, W log bytes and B serialized state bytes. Hash costs are expected. Arithmetic costs assume bounded operand size. Very large BigDecimal and BigInteger operations also depend on digit count.

| Operation | Time | Explanation |
|---|---|---|
| Account / symbol access | O(log U) / O(log S) | TreeMap |
| Active or historical ID lookup | Expected O(1) | Hash indices |
| Best bid, ask, spread | O(log P) | TreeMap first key traversal |
| Side totals, last trade, volume read | O(1) | Cached fields once book located |
| Depth of d levels | O(log P + min(d,P)) per side | Traversal plus detached result |
| Single level order insert/update | Expected O(1) after finding level | LinkedHashMap, including replacement |
| Book insertion | O(log P) | Locate or create level |
| Cancellation | O(log P + log U + log S + log K) | Even a nonempty level requires a tree lookup here. Empty-level deletion also costs O(log P). |
| Preflight including FOK | O(log P + F + 1) | Each visited compatible nonempty level contributes a fill unless stopped |
| Execute or reprice | O((F + 1)(log P + log U + log S + log K + 1)) | Includes per-fill settlement and index changes |
| Same-price reduction | O(log P + log U + log S + log K) | No crossing is possible |
| Close | O(N + D × cancellation cost) | D expiring DAY orders, plus a copy of active values |
| User orders, trades, ledger | O(H), O(T), O(L) respectively | Full scans |
| Portfolio | O(K(log S + log P + 1)) after account lookup | Quote and last-price valuation |
| Checkpoint | O(B) time and extra space | In-memory serialization and forced write |
| Recovery | O(W + B + cost of replayed commands) | Validates the entire prefix |

Use log(n+1) at small sizes. Stored state includes O(U + S + N + H + T + L + R + total positions + price levels) references plus text and receipt payloads. Plans use O(F) scratch space. A depth response uses O(d) space. The queue holds at most its configured number of waiting tasks. Forced disk I/O and waiting behind earlier commands can dominate these CPU costs.
