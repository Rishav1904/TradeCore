package com.tradecore.persistence;

import static java.nio.file.StandardOpenOption.*;

import com.tradecore.engine.Command;
import com.tradecore.engine.Exchange;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.zip.CRC32C;

/** Local, trusted data directory. Full log remains authoritative after checkpoints. */
public final class Journal implements AutoCloseable {
  private final Path file;
  private final FileChannel wal;
  private final CRC32C prefix = new CRC32C();
  private static final int MAGIC = 0x54433031, MAX = 2048, MAX_SNAPSHOT = 256 * 1024 * 1024;

  private record Checkpoint(long crc, Exchange state) implements Serializable {}

  public Journal(Path dir) {
    file = dir.resolve("exchange.snap");
    try {
      Files.createDirectories(dir);
      wal = FileChannel.open(dir.resolve("exchange.wal"), CREATE, READ, WRITE);
      try {
        if (wal.tryLock() == null) throw new IOException("Data directory already in use");
      } catch (IOException | RuntimeException e) {
        wal.close();
        throw e;
      }
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot open journal", e);
    }
  }

  private static int crc(byte[] bytes) {
    CRC32C c = new CRC32C();
    c.update(bytes);
    return (int) c.getValue();
  }

  private static void write(FileChannel out, ByteBuffer data) throws IOException {
    data.flip();
    while (data.hasRemaining()) out.write(data);
    out.force(true);
  }

  private static ByteBuffer frame(byte[] bytes) {
    return ByteBuffer.allocate(bytes.length + 16)
        .putInt(MAGIC)
        .putInt(bytes.length)
        .putInt(~bytes.length)
        .putInt(crc(bytes))
        .put(bytes);
  }

  public void append(long seq, Instant now, String line) {
    byte[] cmd = line.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    byte[] data =
        ByteBuffer.allocate(20 + cmd.length)
            .putLong(seq)
            .putLong(now.getEpochSecond())
            .putInt(now.getNano())
            .put(cmd)
            .array();
    try {
      write(wal, frame(data));
      prefix.update(data);
    } catch (IOException e) {
      throw new UncheckedIOException("Log write failed. Outcome uncertain", e);
    }
  }

  private static ByteBuffer read(FileChannel in, int size) throws IOException {
    var b = ByteBuffer.allocate(size);
    while (b.hasRemaining()) if (in.read(b) < 0) throw new EOFException();
    return b.flip();
  }

  private static byte[] record(FileChannel in, int max) throws IOException {
    long start = in.position();
    var h = read(in, 16);
    int magic = h.getInt(), n = h.getInt(), inverse = h.getInt(), expected = h.getInt();
    if (magic != MAGIC || n < 21 || n > max || inverse != ~n)
      throw new IOException("Invalid frame at " + start);
    byte[] bytes = read(in, n).array();
    if (crc(bytes) != expected) throw new IOException("Checksum mismatch at " + start);
    return bytes;
  }

  public Exchange recover() {
    try {
      var cp = load();
      return scan(cp);
    } catch (IOException e) {
      close();
      throw new UncheckedIOException("Cannot recover exchange", e);
    } catch (RuntimeException e) {
      close();
      throw e;
    }
  }

  private Exchange scan(Checkpoint cp) throws IOException {
    wal.position(0);
    prefix.reset();
    Exchange state = cp == null ? new Exchange() : cp.state();
    long skip = state.sequence(), count = 0;
    while (wal.position() < wal.size()) {
      long start = wal.position();
      byte[] data;
      try {
        data = record(wal, MAX);
      } catch (EOFException tail) {
        if (count < skip) throw new IOException("Log shorter than checkpoint", tail);
        System.err.println("Removing incomplete final WAL record at " + start);
        wal.truncate(start);
        wal.force(true);
        break;
      }
      prefix.update(data);
      var b = ByteBuffer.wrap(data);
      if (b.getLong() != ++count) throw new IOException("Out of sequence at " + start);
      if (count == skip && cp.crc() != prefix.getValue())
        throw new IOException("Checkpoint belongs to another log");
      if (count <= skip) continue;
      var time = Instant.ofEpochSecond(b.getLong(), b.getInt());
      var cmd = Command.parse(java.nio.charset.StandardCharsets.US_ASCII.decode(b).toString());
      if (!cmd.mutating()) throw new IOException("Unexpected query in log");
      state.apply(cmd, time);
      if (state.sequence() != count) throw new IOException("Invalid replay sequence");
    }
    if (count < skip) throw new IOException("Missing log prefix");
    return state;
  }

  public void snapshot(Exchange exchange) {
    Path tmp = file.resolveSibling("exchange.tmp");
    try {
      var bytes = new ByteArrayOutputStream();
      try (var out = new ObjectOutputStream(bytes)) {
        out.writeObject(new Checkpoint(prefix.getValue(), exchange));
      }
      if (bytes.size() > MAX_SNAPSHOT) throw new IOException("Snapshot exceeds 256 MiB");
      try (var channel = FileChannel.open(tmp, WRITE, CREATE, TRUNCATE_EXISTING)) {
        write(channel, frame(bytes.toByteArray()));
      }
      Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    } catch (IOException e) {
      throw new UncheckedIOException("Checkpoint failed. Restart from WAL", e);
    }
  }

  private Checkpoint load() {
    if (!Files.exists(file)) return null;
    try (var in = FileChannel.open(file, READ)) {
      byte[] data = record(in, MAX_SNAPSHOT);
      if (in.position() != in.size()) throw new IOException("Trailing checkpoint data");
      try (var objects = new ObjectInputStream(new ByteArrayInputStream(data))) {
        objects.setObjectInputFilter(
            ObjectInputFilter.Config.createFilter(
                "maxdepth=100;maxarray=10000000;com.tradecore.**;java.base/*;!*"));
        if (objects.readObject() instanceof Checkpoint cp
            && cp.state() != null
            && cp.state().sequence() >= 0) return cp;
        throw new IOException("Invalid snapshot");
      }
    } catch (IOException | ClassNotFoundException e) {
      System.err.println("Ignoring invalid snapshot, replaying log. " + e);
      return null;
    }
  }

  @Override
  public void close() {
    try {
      wal.close();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
