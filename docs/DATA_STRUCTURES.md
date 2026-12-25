# Why these collections

| Data | Representation | Reason and alternative |
|---|---|---|
| Symbols and accounts | TreeMap keyed by canonical ID | Ordered output and deterministic traversal. A hash table could speed isolated lookups. |
| Prices | Two TreeMaps per symbol | Lowest ask and highest bid appear first. A heap also exposes its best element but ordered depth and arbitrary level deletion need extra work. |
| One price | LinkedHashMap from order ID to immutable Order | Insertion order survives value replacement. A deque needs a scan to remove an arbitrary ID. |
| Active IDs | HashMap | Fast owner and activity checks. The historical map could replace it at the cost of scanning inactive orders at close. |
| Order history | LinkedHashMap | Stable creation order, including amendments and rejections |
| Executions and movements | ArrayList | Sequential append and traversal. User history currently scans all entries. |
| Receipts | HashMap keyed by global case-sensitive request ID | Stores normalized payload plus immutable result. No eviction means memory grows. |
| User positions | TreeMap | Stable alphabetical holdings output |
| Command queue | ArrayBlockingQueue | Fixed bound and FIFO removal. One worker owns all mutation. |

## Reference maintenance

A maker fill constructs a new Order. Exchange.replace releases the old outstanding reservation, indexes any remaining amount and asks the level to replace the value under the same key. On full removal the level disappears if its quantity reaches zero. An increase or repricing instead removes the old entry before inserting a new one at the tail.

A level stores the sum of remaining units. A book stores two side totals. Both use checked long arithmetic. Total issuance per symbol is capped at Long.MAX_VALUE. Cumulative volume uses BigInteger because a single share can trade repeatedly. Money uses exact decimal multiplication by whole units. No average price participates in settlement.
