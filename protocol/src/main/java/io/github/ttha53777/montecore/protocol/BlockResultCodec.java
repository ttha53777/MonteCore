package io.github.ttha53777.montecore.protocol;

import io.github.ttha53777.montecore.engine.simulation.BlockResult;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.protocol.message.BlockResultMessage;

/** Converts block results to and from messages, without changing any bits. */
public final class BlockResultCodec {

  private BlockResultCodec() {}

  /** Returns a message with the result of one of the job's blocks. */
  public static BlockResultMessage encode(SimulationJob job, BlockResult result) {
    long firstPath = job.firstPath(result.block());
    BlockResultMessage.Builder builder = BlockResultMessage.newBuilder().setBlock(result.block());
    for (long path : result.paths()) {
      builder.addPathOffsets(Math.toIntExact(path - firstPath));
    }
    for (double loss : result.losses()) {
      builder.addLosses(loss);
    }
    return builder.build();
  }

  /**
   * Returns the result that a message describes.
   *
   * @throws IllegalArgumentException if it cannot be a result of the job
   */
  public static BlockResult decode(SimulationJob job, BlockResultMessage message) {
    long firstPath = job.firstPath(message.getBlock());
    long[] paths =
        message.getPathOffsetsList().stream().mapToLong(offset -> firstPath + offset).toArray();
    double[] losses = message.getLossesList().stream().mapToDouble(Double::doubleValue).toArray();
    return BlockResult.of(job, message.getBlock(), paths, losses);
  }
}
