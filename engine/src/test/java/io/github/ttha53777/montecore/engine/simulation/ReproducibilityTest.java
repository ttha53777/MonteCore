package io.github.ttha53777.montecore.engine.simulation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import io.github.ttha53777.montecore.engine.GoldenJob;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Results must be bit-identical however a job is executed, so nothing here uses a tolerance. */
class ReproducibilityTest {

  @ParameterizedTest
  @EnumSource
  void matchesTheGoldenResultWithAnyThreadCount(GoldenJob golden) throws InterruptedException {
    for (int threads : new int[] {1, 2, 8}) {
      SimulationResult result = LocalRunner.run(golden.job(), threads);

      assertEquals(golden.risk(), result.risk());
      assertEquals(golden.contributions(), result.contributions(threads));
    }
  }

  @ParameterizedTest
  @ValueSource(longs = {1, 2, 3})
  void matchesTheGoldenResultWhenBlocksFinishInShuffledOrder(long shuffleSeed)
      throws InterruptedException {
    SimulationJob job = GoldenJob.LINEAR.job();
    List<Integer> blocks = new ArrayList<>(IntStream.range(0, job.blockCount()).boxed().toList());
    Collections.shuffle(blocks, new Random(shuffleSeed));

    RiskAggregator aggregator = new RiskAggregator(job);
    for (int block : blocks) {
      aggregator.add(BlockSimulator.simulate(job, block));
    }

    assertEquals(GoldenJob.LINEAR.risk(), aggregator.result().risk());
    assertEquals(GoldenJob.LINEAR.contributions(), aggregator.result().contributions(1));
  }

  @Test
  void seedChangesTheResult() throws InterruptedException {
    SimulationJob job = GoldenJob.LINEAR.job();
    SimulationJob reseeded =
        new SimulationJob(
            job.model(),
            job.portfolio(),
            job.horizonYears(),
            job.confidence(),
            job.seed() + 1,
            job.pathCount(),
            job.blockSize());

    assertNotEquals(GoldenJob.LINEAR.risk(), LocalRunner.run(reseeded, 1).risk());
  }
}
