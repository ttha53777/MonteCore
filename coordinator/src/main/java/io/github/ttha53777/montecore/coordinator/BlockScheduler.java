package io.github.ttha53777.montecore.coordinator;

import java.util.BitSet;
import java.util.OptionalInt;

/**
 * Decides which block a worker simulates next. Not safe for use by multiple threads.
 *
 * <p>Going around the unfinished blocks in a circle hands out each block once, and then repeats the
 * ones that were handed out longest ago. Repeating is safe, because every copy gives the same
 * result. A block is therefore never lost with its worker, and nothing has to detect that a worker
 * failed.
 */
final class BlockScheduler {

  private final BitSet unfinished = new BitSet();
  private int next;

  BlockScheduler(int blockCount) {
    unfinished.set(0, blockCount);
  }

  /** Returns a block to simulate, or nothing if all are finished. */
  OptionalInt next() {
    int block = unfinished.nextSetBit(next);
    if (block < 0) {
      block = unfinished.nextSetBit(0);
    }
    if (block < 0) {
      return OptionalInt.empty();
    }
    next = block + 1;
    return OptionalInt.of(block);
  }

  void finish(int block) {
    unfinished.clear(block);
  }

  boolean allFinished() {
    return unfinished.isEmpty();
  }
}
