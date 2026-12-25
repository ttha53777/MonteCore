package io.github.ttha53777.montecore.coordinator;

import io.github.ttha53777.montecore.engine.simulation.SimulationJob;
import io.github.ttha53777.montecore.engine.simulation.SimulationResult;
import io.github.ttha53777.montecore.protocol.MessageLimits;
import io.grpc.Server;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/** Runs a whole job on workers that connect over the network. */
public final class ClusterRunner implements AutoCloseable {

  private static final int SHUTDOWN_SECONDS = 5;

  private final CoordinatorService service;
  private final Server server;

  private ClusterRunner(CoordinatorService service, Server server) {
    this.service = service;
    this.server = server;
  }

  /**
   * Runs the job. The result is bit-identical to running it on one machine, whichever workers take
   * part. Waits for as long as there are none.
   *
   * <p>There is no authentication or encryption. Anyone who can reach the address can read the
   * portfolio and send false results, so it must be on a trusted private network.
   *
   * @param address where workers connect; use the loopback address to accept only workers on this
   *     machine
   * @throws IllegalArgumentException if the job is too large to send to workers
   * @throws IOException if the address cannot be used
   * @throws InterruptedException if interrupted while waiting, which abandons the job
   * @throws IllegalStateException if the job fails; its cause is the failure
   */
  public static SimulationResult run(SimulationJob job, InetSocketAddress address)
      throws IOException, InterruptedException {
    try (ClusterRunner runner = start(job, address)) {
      return runner.await();
    }
  }

  static ClusterRunner start(SimulationJob job, InetSocketAddress address) throws IOException {
    CoordinatorService service = new CoordinatorService(job);
    Server server =
        NettyServerBuilder.forAddress(address)
            .maxInboundMessageSize(MessageLimits.MAX_BYTES)
            .addService(service)
            .build()
            .start();
    return new ClusterRunner(service, server);
  }

  int port() {
    return server.getPort();
  }

  SimulationResult await() throws InterruptedException {
    try {
      return service.result().get();
    } catch (ExecutionException e) {
      throw new IllegalStateException("Simulation failed", e.getCause());
    }
  }

  /**
   * Closes the address and all connections, after which workers wait for the next job. Calls in
   * progress are cut off, because nothing they say matters once the job is over.
   */
  @Override
  public void close() {
    try {
      boolean unused = server.shutdownNow().awaitTermination(SHUTDOWN_SECONDS, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
