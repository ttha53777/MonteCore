package io.github.ttha53777.montecore.protocol;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.ttha53777.montecore.engine.GoldenJob;
import io.github.ttha53777.montecore.engine.simulation.BlockResult;
import io.github.ttha53777.montecore.engine.simulation.BlockSimulator;
import io.github.ttha53777.montecore.engine.simulation.RiskAggregator;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.protocol.message.BlockResultMessage;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class BlockResultCodecTest {

  @ParameterizedTest
  @EnumSource
  void convertedResultsGiveTheGoldenResult(GoldenJob golden) throws Exception {
    SimulationJob job = golden.job();
    RiskAggregator aggregator = new RiskAggregator(job);
    for (int block = 0; block < job.blockCount(); block++) {
      aggregator.add(sendAndReceive(job, BlockSimulator.simulate(job, block)));
    }

    assertEquals(golden.risk(), aggregator.result().risk());
    assertEquals(golden.contributions(), aggregator.result().contributions(1));
  }

  /** The last path is beyond the range of an int, and assertArrayEquals tells 0.0 from -0.0. */
  @Test
  void keepsExtremeValues() throws Exception {
    SimulationJob job = resized(5_000_000_000L, 5);
    int block = job.blockCount() - 1;
    long[] paths = LongStream.range(4_999_999_995L, 5_000_000_000L).toArray();
    double[] losses = {-0.0, 0.0, Double.MIN_VALUE, -Double.MAX_VALUE, Math.nextUp(1.0)};

    BlockResult received = sendAndReceive(job, BlockResult.of(job, block, paths, losses));

    assertEquals(block, received.block());
    assertArrayEquals(paths, received.paths());
    assertArrayEquals(losses, received.losses());
  }

  /** The design promises at most 11 bytes per path. */
  @Test
  void messagesAreSmall() {
    SimulationJob job = resized(1_000_000, 100_000);
    BlockResult result = BlockSimulator.simulate(job, 0);

    int size = BlockResultCodec.encode(job, result).getSerializedSize();

    assertTrue(size <= 11 * result.paths().length + 20, "Size was " + size);
  }

  @Test
  void rejectsAnOffsetOutsideTheBlock() {
    SimulationJob job = GoldenJob.LINEAR.job();
    BlockResultMessage.Builder message =
        BlockResultCodec.encode(job, BlockSimulator.simulate(job, 0)).toBuilder();
    message.setPathOffsets(message.getPathOffsetsCount() - 1, -1);

    assertThrows(
        IllegalArgumentException.class, () -> BlockResultCodec.decode(job, message.build()));
  }

  @Test
  void rejectsAnUnknownBlock() {
    SimulationJob job = GoldenJob.LINEAR.job();
    BlockResultMessage message = BlockResultMessage.newBuilder().setBlock(-1).build();

    assertThrows(IllegalArgumentException.class, () -> BlockResultCodec.decode(job, message));
  }

  private static SimulationJob resized(long pathCount, int blockSize) {
    SimulationJob job = GoldenJob.LINEAR.job();
    return new SimulationJob(
        job.model(),
        job.portfolio(),
        job.horizonYears(),
        job.confidence(),
        job.seed(),
        pathCount,
        blockSize);
  }

  private static BlockResult sendAndReceive(SimulationJob job, BlockResult result)
      throws Exception {
    byte[] bytes = BlockResultCodec.encode(job, result).toByteArray();
    return BlockResultCodec.decode(job, BlockResultMessage.parseFrom(bytes));
  }
}
