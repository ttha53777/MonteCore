package io.github.ttha53777.montecore.engine.simulation;

import java.util.Collections;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;

/** Runs numbered tasks on several threads. */
final class Parallel {

  private Parallel() {}

  /**
   * Runs every task from 0 to {@code tasks - 1} once, in no particular order, and waits for them.
   *
   * @throws InterruptedException if interrupted while waiting; tasks already running are finished
   *     first and the rest are abandoned
   * @throws IllegalStateException if a task fails; its cause is the failure
   */
  static void run(int tasks, int threads, IntConsumer task) throws InterruptedException {
    if (threads <= 0) {
      throw new IllegalArgumentException("Thread count must be positive: " + threads);
    }
    AtomicInteger next = new AtomicInteger();
    Callable<Void> worker =
        () -> {
          try {
            int index;
            while ((index = next.getAndIncrement()) < tasks) {
              task.accept(index);
            }
            return null;
          } catch (Throwable failure) {
            next.set(tasks); // Stop the other workers from starting more tasks.
            throw failure;
          }
        };

    try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
      try {
        for (Future<Void> finished : executor.invokeAll(Collections.nCopies(threads, worker))) {
          finished.get();
        }
      } catch (ExecutionException e) {
        throw new IllegalStateException("Simulation failed", e.getCause());
      } finally {
        next.set(tasks);
      }
    }
  }
}
