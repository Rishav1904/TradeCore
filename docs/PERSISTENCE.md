# WAL and checkpoints

Journal holds an exclusive file lock for the lifetime of a data directory. Use local trusted storage. Keep the WAL with its matching checkpoint.

## Commit protocol

Engine.process parses and checks request IDs. For a fresh mutation it samples the injected Clock once and writes the following big-endian frame to exchange.wal.

| Field | Bytes |
|---|---|
| TC01 magic, payload length, bitwise inverse of length, CRC32C of payload | 4 each |
| Mutation sequence and epoch seconds | 8 each |
| Nanoseconds | 4 |
| Original ASCII command with optional request ID | Up to 1,024 |

The channel is forced with metadata before applying the command. A reply is returned after execution and any scheduled checkpoint. A crash after force but before a response can leave a committed command. Reopen and retry with the same global ID. Identical normalized commands return the original outcome, including business rejections. Command, user and symbol case and whitespace normalize. Names retain case. Numeric spellings, explicit defaults and request ID case matter. Parse errors have no receipt.

## Recovery

1. Load exchange.snap if present. Validate framing, size, checksum, filter and checkpoint type. An unreadable or incomplete snapshot is ignored with a warning. A leftover exchange.tmp is ignored.
2. Scan every WAL frame, including the checkpoint prefix. Require consecutive sequences, valid sizes, matching CRCs and the expected rolling prefix CRC at the checkpoint boundary. A mismatched prefix or missing checkpointed history stops startup.
3. Replay only subsequent commands using their recorded instants. Without a usable checkpoint replay all commands. The same comparator, FIFO operations and IDs reconstruct state. No command is appended during replay.
4. Truncate an incomplete last frame to its starting offset and force the truncation. A complete frame with an invalid checksum or length fails startup. A partial tail predating the checkpoint fails closed.

SAVE and the automatic interval serialize the whole Exchange and prefix checksum. The temporary file is forced and atomically renamed on the same filesystem. A filesystem without atomic moves can fail checkpointing. Use -Dtradecore.snapshot=0 to disable automatic checkpoints or set the mutation count, default 1,000.

## Limits and incident handling

A failed append, force or checkpoint stops further processing. Preserve a copy of the directory, correct storage problems and restart. Never silently skip a damaged internal command. The implementation trusts FileChannel.force and local filesystem guarantees. It does not force parent directory entries, replicate data or detect deletion of complete final frames beyond the latest checkpoint. CRC is accidental corruption detection. Never open untrusted Java serialization data. Snapshot compatibility depends on class versions. Keep command semantics stable for WAL replay.

The snapshot limit is 256 MiB with an additional object input filter. Serializing it uses extra heap. The full WAL and histories grow indefinitely. Checkpoints save re-execution work but still require a linear integrity scan. The isolated demo and Engine.memory have no durability. See RestartTest, MoreRecoveryTest and TerminalTest.abruptExit.
