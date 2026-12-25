package io.github.ttha53777.montecore.coordinator;

import io.github.ttha53777.montecore.engine.simulation.BlockResult;
import io.github.ttha53777.montecore.engine.simulation.RiskAggregator;
import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.engine.simulation.SimulationResult;
import io.github.ttha53777.montecore.protocol.BlockResultCodec;
import io.github.ttha53777.montecore.protocol.JobCodec;
import io.github.ttha53777.montecore.protocol.MessageLimits;
import io.github.ttha53777.montecore.protocol.SourceDigest;
import io.github.ttha53777.montecore.protocol.message.BlockResultMessage;
import io.github.ttha53777.montecore.protocol.message.CoordinatorGrpc;
import io.github.ttha53777.montecore.protocol.message.GetBlockRequest;
import io.github.ttha53777.montecore.protocol.message.GetBlockResponse;
import io.github.ttha53777.montecore.protocol.message.GetJobRequest;
import io.github.ttha53777.montecore.protocol.message.GetJobResponse;
import io.github.ttha53777.montecore.protocol.message.PutResultRequest;
import io.github.ttha53777.montecore.protocol.message.PutResultResponse;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.lang.System.Logger;
import java.lang.System.Logger.Level;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Hands out the blocks of one job and merges their results. */
class CoordinatorService extends CoordinatorGrpc.CoordinatorImplBase {

  private static final Logger LOG = System.getLogger(CoordinatorService.class.getName());

  private final String jobId = UUID.randomUUID().toString();
  private final SimulationJob job;
  private final GetJobResponse jobResponse;
  private final CompletableFuture<SimulationResult> result = new CompletableFuture<>();

  // Guarded by this.
  private final BlockScheduler scheduler;
  private final RiskAggregator aggregator;
  private final byte[][] resultDigests;

  /**
   * Prepares to run a job.
   *
   * @throws IllegalArgumentException if the job is too large to send
   */
  CoordinatorService(SimulationJob job) {
    this.job = job;
    this.jobResponse =
        GetJobResponse.newBuilder().setJobId(jobId).setJob(JobCodec.encode(job)).build();
    MessageLimits.check(job, jobResponse.getJob());
    this.scheduler = new BlockScheduler(job.blockCount());
    this.aggregator = new RiskAggregator(job);
    this.resultDigests = new byte[job.blockCount()][];
  }

  /** Completes when every block has a result, or when the job has failed. */
  CompletableFuture<SimulationResult> result() {
    return result;
  }

  @Override
  public void getJob(GetJobRequest request, StreamObserver<GetJobResponse> response) {
    if (!request.getSourceDigest().equals(SourceDigest.value())) {
      LOG.log(Level.WARNING, "Refused a worker that was built from different source code");
      response.onError(
          Status.FAILED_PRECONDITION
              .withDescription("Worker and coordinator were built from different source code")
              .asRuntimeException());
      return;
    }
    reply(response, jobResponse);
  }

  @Override
  public void getBlock(GetBlockRequest request, StreamObserver<GetBlockResponse> response) {
    GetBlockResponse.Builder reply = GetBlockResponse.newBuilder();
    if (request.getJobId().equals(jobId) && !result.isDone()) {
      synchronized (this) {
        scheduler.next().ifPresent(reply::setBlock);
      }
    }
    reply(response, reply.build());
  }

  @Override
  public void putResult(PutResultRequest request, StreamObserver<PutResultResponse> response) {
    if (request.getJobId().equals(jobId) && !result.isDone()) {
      try {
        accept(request);
      } catch (RuntimeException e) {
        // Every worker runs the same code, so a result that cannot be used means that it is broken.
        result.completeExceptionally(e);
      }
    }
    reply(response, PutResultResponse.getDefaultInstance());
  }

  private void accept(PutResultRequest request) {
    switch (request.getOutcomeCase()) {
      case RESULT -> merge(request.getResult());
      case ERROR -> throw new ArithmeticException(request.getError());
      case OUTCOME_NOT_SET -> throw new IllegalArgumentException("A worker sent an empty result");
    }
  }

  private void merge(BlockResultMessage message) {
    BlockResult blockResult = BlockResultCodec.decode(job, message);
    int block = blockResult.block();
    byte[] digest = digest(message);
    synchronized (this) {
      if (resultDigests[block] != null) {
        if (!MessageDigest.isEqual(resultDigests[block], digest)) {
          throw new IllegalStateException(
              "Two workers gave different results for block "
                  + block
                  + ", so the job's result cannot be trusted");
        }
        return;
      }
      resultDigests[block] = digest;
      aggregator.add(blockResult);
      scheduler.finish(block);
      if (scheduler.allFinished()) {
        result.complete(aggregator.result());
      }
    }
  }

  private static byte[] digest(BlockResultMessage message) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(message.toByteArray());
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("Every Java platform has SHA-256", e);
    }
  }

  private static <T> void reply(StreamObserver<T> response, T message) {
    response.onNext(message);
    response.onCompleted();
  }
}
