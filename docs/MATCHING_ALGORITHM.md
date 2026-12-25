# Price and time priority

Read OrderBook.plan before Exchange.execute. The former calculates fills against the opposite side without changing it. The latter checks risk and commits the plan on the same writer.

1. Validate user, symbol, positive integer quantity, session, price and time policy. Require the full limit buy notional or the entire sell quantity, including for IOC. A replacement can reuse its own existing reservation.
2. Visit asks ascending for a buy, bids descending for a sell. Stop at the first unacceptable price. A market order has no price comparison.
3. Walk the FIFO. If the next maker has the incoming user ID, stop and cancel the aggressor's remainder. Preserve earlier fills for ordinary orders. Reject an amendment that encounters itself, preserving the old order. FOK discards the whole plan on any shortfall.
4. Take the smaller remaining quantity. A market buy also caps this by floor of remaining budget divided by maker price. Budget starts at the smaller of the spending ceiling and free cash. A budget-limited partial cannot get a better ask deeper in the book.
5. Validate outstanding quantity and execution counter limits. Commit only after these checks. Reserve the incoming limit or sell quantity, update each maker, release the consumed reservations and transfer assets at the maker price. The budget check protects transient market buys during the exclusive turn.
6. A completed order is FILLED. IOC, failed FOK and self-blocked residuals become CANCELLED. Only GTC and DAY limit residuals rest. CLOSE_MARKET expires DAY remainders. Existing GTC orders survive and can be cancelled while closed.

## Worked example

With funded users and allocated shares, bids of 10 at 100 and 20 at 105 face a sell of 15 at 103. The bid at 105 wins. The buyer pays 1,575, keeps 525 reserved, and holds 15 shares. The seller receives 1,575. The remaining bid ladder is 105 × 5 followed by 100 × 10.

For a second example, two different sellers offer 3 at 10 and 2 at 12. A market buy for 5 with a cap of 53 buys 3 at 10 and 1 at 12 under IOC. FOK with the same inputs executes zero. With a cap of 54 and sufficient available funds, FOK executes both levels. The average is 10.80.

## Amendments

MODIFY takes new **remaining** units. Original 10, already filled 4, new remaining 3 implies an effective target of 7. The recorded original stays 10. A later fill of 3 makes it FILLED with executed 7. Remaining zero is invalid for MODIFY. Use CANCEL. No-op and same-price reductions keep priority. A price change or increase receives the current command sequence as its new priority. Creation sequence and ID never change.

After a normal match the opposing side is exhausted, the incoming quantity is exhausted or the next price is incompatible. In the self-block and budget cases the residual never rests. These cases explain why the resting book stays uncrossed.
