package io.github.ttha53777.montecore.protocol;

import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.protocol.message.JobMessage;

/** The size of messages. */
public final class MessageLimits {

  /** The largest message that coordinators and workers accept. */
  public static final int MAX_BYTES = 64 << 20;

  /** Room for the parts of a message that do not grow with the job. */
  private static final int OVERHEAD_BYTES = 1024;

  /** A loss takes 8 bytes, and a path offset at most 5. */
  private static final int MAX_BYTES_PER_PATH = 13;

  private MessageLimits() {}

  /**
   * Checks that a job and the results of its blocks can be sent.
   *
   * @param message the job as a message
   * @throws IllegalArgumentException if they might be too large
   */
  public static void check(SimulationJob job, JobMessage message) {
    int limit = MAX_BYTES - OVERHEAD_BYTES;
    if (message.getSerializedSize() > limit) {
      throw new IllegalArgumentException(
          "Job is too large to send to workers: "
              + message.getSerializedSize()
              + " bytes, and the limit is "
              + limit);
    }
    // No other block is larger than the first.
    long resultBytes = (long) job.resultPathsInBlock(0) * MAX_BYTES_PER_PATH;
    if (resultBytes > limit) {
      throw new IllegalArgumentException(
          "Block size "
              + job.blockSize()
              + " could give results of "
              + resultBytes
              + " bytes, and the limit is "
              + limit);
    }
  }
}
