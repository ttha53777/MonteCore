package io.github.ttha53777.montecore.worker;

/** Runs a worker until the process is stopped. */
public final class WorkerMain {

  private WorkerMain() {}

  /** Expects the coordinator's host and port, and optionally the number of threads. */
  public static void main(String[] args) throws InterruptedException {
    if (args.length < 2 || args.length > 3) {
      System.err.println("Usage: worker <coordinator host> <port> [threads]");
      System.exit(2);
    }
    int threads =
        args.length == 3 ? Integer.parseInt(args[2]) : Runtime.getRuntime().availableProcessors();
    new Worker(args[0], Integer.parseInt(args[1]), threads).run();
  }
}
