package io.github.ttha53777.montecore.coordinator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class BlockSchedulerTest {

  private final BlockScheduler scheduler = new BlockScheduler(4);

  @Test
  void handsOutEveryBlockOnceBeforeRepeatingAny() {
    assertNext(0, 1, 2, 3, 0, 1, 2, 3, 0);
  }

  @Test
  void repeatsOnlyUnfinishedBlocksStartingWithTheOldest() {
    assertNext(0, 1);
    scheduler.finish(0);
    assertNext(2, 3);
    scheduler.finish(2);

    assertNext(1, 3, 1, 3);
  }

  @Test
  void finishesWhenEveryBlockIsFinished() {
    for (int block = 0; block < 4; block++) {
      assertFalse(scheduler.allFinished());
      scheduler.finish(block);
    }

    assertTrue(scheduler.allFinished());
    assertEquals(OptionalInt.empty(), scheduler.next());
  }

  private void assertNext(int... blocks) {
    for (int block : blocks) {
      assertEquals(OptionalInt.of(block), scheduler.next());
    }
  }
}
