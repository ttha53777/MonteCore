# Design: distributed execution

**Status: approved.** Everything here is implemented. [Speedup](../benchmarks.md#speedup-on-several-machines) has
been measured on up to four workers.

## What this is for

One machine is enough for ordinary jobs. It runs 50 worst-of options over 20,000 paths in about 5 seconds, and
one million paths in about 3 minutes ([measurements](options.md#gate-result)). A cluster helps only when a
portfolio is many times larger, or when much higher precision is needed. Reports must say so, and must show
where a cluster is slower.

The goal is therefore narrow: run the same job on several machines, get exactly the same bits, and lose
nothing but time when a worker fails.

## Overview

```
  caller's program                            worker process (any number)
  +--------------------------+                +-------------------------+
  | ClusterRunner.run(job)   |  <-- gRPC ---  | one loop per thread:    |
  |   hands out blocks       |                |   ask for a block       |
  |   RiskAggregator         |                |   BlockSimulator        |
  +--------------------------+                |   return the result     |
                                              +-------------------------+
```

`ClusterRunner.run(job)` is the cluster's version of `LocalRunner.run(job, threads)`. It starts a gRPC server,
hands out blocks, merges results with the existing `RiskAggregator`, and returns the same `SimulationResult`.
Workers are separate processes. They connect to a given address, keep retrying until it answers, and serve one
job after another.

The coordinator is thus a library inside the caller's program, not a service. A service would need a
submission API, job storage, a job file format, and a way to fetch results. None of these is needed to run a
job on several machines, and a service can be built around the library later. The cost is that one coordinator
runs one job at a time, and the caller's program must stay alive until the job ends.

## Protocol

Workers start every call, so only the coordinator needs an open port.

| Call | Worker sends | Coordinator returns |
|---|---|---|
| `GetJob` | Source digest | Job ID and all the job's inputs |
| `GetBlock` | Job ID | A block, or "job over" |
| `PutResult` | Job ID, block, worst paths and losses, or an error | Acknowledgement |

- **Each thread handles one block at a time.** It waits for one round trip between blocks. At 1,000 paths, a
  block of the test portfolio takes about 1.5 seconds on one core, so fetching blocks in advance would gain
  almost nothing. Jobs with very short blocks will be slow, and should use larger blocks or one machine.
- **Workers receive inputs, not derived values.** They rebuild the matrix factors and pricing random numbers,
  which are deterministic. This happens once per worker for each job, because portfolios are shared between
  threads. The constructors also validate everything again.
- **The order of positions and assets is part of the job.** It decides which random numbers each one gets.
- **Versions must match exactly.** A different engine could return plausible but different bits. The build
  computes a digest of the engine's and protocol's source, and the coordinator refuses workers whose digest
  differs.
- **A worker never has to wait for a block.** Until the job is over, there is always an unfinished one to repeat.
- **Losses travel as 64-bit values**, so no bits change. Tests must include `-0.0` and subnormal numbers.

### Message sizes

These are calculated. A result needs at most 11 bytes per path it returns, which a test checks for one block of
100,000 paths.

| Message | Size |
|---|---:|
| Result, 1,000-path block | at most 10 KB |
| All results, 1 million paths at 99% confidence | about 10 MB |
| Job with 1,000 assets | about 4 MB, nearly all of it correlations |

Correlation matrices are symmetric, so only the half below the diagonal is sent. gRPC's default limit is 4 MB, so
it will be raised to 64 MB, which is enough for about 4,000 assets. A job that could exceed the limit is
rejected before it starts.

This also answers an open question in the architecture. Price histories never need to reach workers, because
only the fitted model is sent. Historical simulation is fast and stays on one machine.

## When a worker is lost

The architecture proposed leases that expire. A simpler rule works better:

> When no unassigned blocks are left, an idle worker receives the unfinished block with the fewest copies, and
> the oldest first among those. The first result counts.

Repeating a block is always safe, because it is deterministic. The coordinator does not need to know whether
a worker is dead, disconnected, or slow. There are no clocks, heartbeats, or timeouts to set.

The rules were compared in a throwaway simulation of the scheduler: 4 workers with 8 threads each, 1,000
blocks averaging about 1.5 seconds, and 200 runs per case. The table shows the mean job time in seconds.

| Rule | No failure | One worker dies | Dies near the end | One worker 10 times slower |
|---|---:|---:|---:|---:|
| Lease of 1 s | 95 | 118 | 111 | 125 |
| Lease of 5 s | 49 | 56 | 53 | 70 |
| Lease of 30 s | 49 | 63 | 78 | 76 |
| Lease of 60 s | 49 | 88 | 108 | 76 |
| Repeat when idle | 49 | 56 | 50 | 64 |

A lease works well only if its length suits the block time, which depends on the job and the machine. If it is
too short, nearly every block runs twice.

The cost of repeating when idle is about 35 extra blocks of 1,000, run by threads that had nothing else to do.
The simulation assumes that every worker has its own processors. Workers that share one machine, as in a
Docker Compose cluster, will slow each other down at the end of a job.

### Other failures

| Failure | What happens |
|---|---|
| A loss is not finite | The job fails with that error. Every worker would get the same one |
| A worker runs out of memory or crashes | Its blocks are repeated elsewhere |
| Two results for a block differ | The job fails, because reproducibility is broken |
| A malformed result: wrong paths, wrong count, or a loss that is not finite | The job fails |
| A connection is lost | The worker drops its current blocks and joins again. They are repeated |
| Every worker is lost | The job waits for one to connect. The caller can interrupt it |
| The coordinator is lost | The job is lost. Phase 4 adds a log of completed blocks |

To compare results, the coordinator keeps a digest of each block's first one. This can only check copies that
arrive before the job ends, so it is a safeguard and not proof that every result is right.

## Risk contributions

Contributions stay on the coordinator, which replays the worst paths on its own threads. For the test
portfolio at one million paths that took 1.5 seconds, against 194 for the simulation.

The replay is about 1% of the work, so it takes as long as the rest of the job when the cluster has about 100
times as many cores as the coordinator. It could be distributed as well if that ever matters.

## Security

There is no authentication or encryption, so this is only for a trusted private network. The caller must say
which address to listen on. Anyone who can reach the port can read the portfolio and send false
results.

## Modules and dependencies

- `protocol`: the messages, and their conversion to and from engine types.
- `coordinator`: `ClusterRunner`.
- `worker`: the worker program.

gRPC and Protobuf become the first runtime dependencies. `engine` still has none and does not know about them.
It needed a few additions: accessors for a job's inputs, and a public way to read and rebuild a block result.

## Proposal

Three pull requests, in this order:

1. **`protocol`.** Test that converted jobs give identical bits, for all three golden jobs.
2. **`coordinator` and `worker`.** Test with real gRPC connections, including workers that die, hang, or
   return wrong results.
3. **Docker Compose and measurements.** CI runs the golden jobs on a cluster and kills a worker partway.

## Measuring it

- The comparison is always with the best result of one machine using all its cores.
- A Compose cluster on one laptop can show that results are identical and what distribution costs. It
  **cannot** show a speedup, because all its workers share the same processors. The cost is measured with worker
  processes instead of containers, because Docker on macOS runs in a virtual machine
  ([results](../benchmarks.md#cost-of-distribution)).
- Speedup needs several real machines ([results](../benchmarks.md#speedup-on-several-machines)). No document may claim
  one that has not been measured on them.
- Results will include a linear portfolio, where the cluster is expected to lose.

## Decisions

All three were approved as written.

1. **Coordinator:** a library inside the caller's program. *Alternative:* a long-running service that accepts
   jobs, which is more familiar but adds an API, storage, and a job format before any of them is needed.
2. **Lost workers:** repeat unfinished blocks when workers are idle, starting in Phase 3. *Alternative:* leases
   with expiry in Phase 4, as the roadmap says now. Until then, one lost worker would have hung a job.
3. **Speedup:** rent several identical machines for a short time to measure it. *Alternative:* publish only
   the cost of distribution, and make no claim about speed.
