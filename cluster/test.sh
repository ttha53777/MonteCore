#!/usr/bin/env bash
# Runs jobs on a Docker cluster, kills a worker during the first, and checks every result.
# Usage: ./gradlew installDist && cluster/test.sh
set -euo pipefail
cd "$(dirname "$0")"

fail() {
  echo "FAILED: $1" >&2
  docker compose logs --no-color >&2
  exit 1
}

# Waits up to 60 seconds for a container to log some text.
wait_for_log() {
  for _ in $(seq 120); do
    if [[ "$(docker logs "$1" 2>&1)" == *"$2"* ]]; then
      return
    fi
    sleep 0.5
  done
  fail "'$2' was not logged"
}

trap 'docker compose down --timeout 0' EXIT
docker compose up --build --detach

coordinator=$(docker compose ps --quiet coordinator)
workers=$(docker compose ps --quiet worker)
victim=${workers%%$'\n'*} # The first line. Piping to head can fail, because it stops reading early.

wait_for_log "$victim" "Started job"
sleep 3 # Let it finish some blocks, and be in the middle of others.
docker kill "$victim"
if [[ "$(docker logs "$coordinator" 2>&1)" == *"Long job finished"* ]]; then
  fail "the job was over before the worker was killed"
fi
echo "Killed a worker while the job was running"

for _ in $(seq 300); do
  state=$(docker inspect --format '{{.State.Status}} {{.State.ExitCode}}' "$coordinator")
  [[ "$state" == running* ]] || break
  sleep 1
done
[[ "$state" == "exited 0" ]] || fail "the check ended as '$state'"
docker logs "$coordinator"
