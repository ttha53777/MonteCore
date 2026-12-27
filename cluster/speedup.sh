#!/usr/bin/env bash
# Rents identical AWS machines, times jobs on one of them and on clusters of them, and deletes everything.
# This costs money. Needs the AWS CLI, signed in, and a region set.
#
# Usage: ./gradlew installDist && cluster/speedup.sh <results directory>
#
# Settings, from the environment:
#   TYPE      x86-64 machine type (c7a.2xlarge)
#   CLUSTERS  numbers of workers to measure ("1 2 4"); empty to use only one machine
#   ROUNDS    times to repeat everything (3)
#   KILL      1 to also kill a worker during the long job, on the largest cluster (1)
#   SCREENED  1 to also time one machine that prices only the paths that could matter (0)
#   STUDY     random portfolios for the screening study, such as "5000 500"; empty to skip it ("")
#   JMH       1 to first run every JMH benchmark on one machine (0)
#   MINUTES   machines delete themselves after this long, even if this script dies (120)
set -euo pipefail

results=${1:?Usage: cluster/speedup.sh <results directory>}
TYPE=${TYPE:-c7a.2xlarge}
CLUSTERS=${CLUSTERS-1 2 4}
ROUNDS=${ROUNDS:-3}
KILL=${KILL:-1}
SCREENED=${SCREENED:-0}
STUDY=${STUDY:-}
JMH=${JMH:-0}
MINUTES=${MINUTES:-120}

PORT=7070
PACKAGE=io.github.ttha53777.montecore
export AWS_PAGER=""

cd "$(dirname "$0")/.."
mkdir -p "$results"
[[ ! -e "$results/times.csv" ]] || { echo "$results already has results" >&2; exit 1; }

largest=0
for workers in $CLUSTERS; do
  if ((workers > largest)); then largest=$workers; fi
done

name=montecore-speedup-$(date +%s)
temp=$(mktemp -d)
group=""

machines() {
  aws ec2 describe-instances --output text \
    --filters "Name=tag:Name,Values=$name" "Name=instance-state-name,Values=pending,running,stopping,stopped" \
    --query "Reservations[].Instances[].$1"
}

clean_up() {
  local status=$?
  trap - EXIT
  set +e
  echo "Deleting everything"
  local ids
  ids=$(machines InstanceId)
  if [[ -n "$ids" ]]; then
    aws ec2 terminate-instances --instance-ids $ids > /dev/null
    aws ec2 wait instance-terminated --instance-ids $ids
  fi
  aws ec2 delete-key-pair --key-name "$name" > /dev/null
  [[ -z "$group" ]] || aws ec2 delete-security-group --group-id "$group" > /dev/null
  rm -rf "$temp"
  ids=$(machines InstanceId) && [[ -z "$ids" ]] && echo "No machines are left" \
    || { echo "CHECK THE AWS CONSOLE: machines named $name may still be running" >&2; status=1; }
  exit "$status"
}
trap clean_up EXIT
trap 'exit 130' INT TERM HUP

remote() {
  local host=$1
  shift
  ssh -n -i "$temp/key" -o UserKnownHostsFile="$temp/hosts" -o StrictHostKeyChecking=accept-new \
    -o ConnectTimeout=10 -o ServerAliveInterval=15 -o LogLevel=ERROR "ec2-user@$host" "$@"
}

retry() {
  for _ in $(seq 60); do
    if "$@" 2> /dev/null; then return; fi
    sleep 5
  done
  echo "Gave up on: $*" >&2
  return 1
}

# Only this computer can sign in to the machines, and only they can reach the coordinator.
ssh-keygen -q -t ed25519 -N "" -f "$temp/key"
aws ec2 import-key-pair --key-name "$name" --public-key-material "fileb://$temp/key.pub" > /dev/null
group=$(aws ec2 create-security-group --group-name "$name" --description "MonteCore benchmark" \
  --query GroupId --output text)
own_address=$(curl -fsS -m 20 https://checkip.amazonaws.com)
aws ec2 authorize-security-group-ingress --group-id "$group" --protocol tcp --port 22 \
  --cidr "$own_address/32" > /dev/null
aws ec2 authorize-security-group-ingress --group-id "$group" --protocol tcp --port "$PORT" \
  --source-group "$group" > /dev/null

cat > "$temp/start.sh" << END
#!/bin/bash
shutdown -h +$MINUTES
dnf install -y java-21-amazon-corretto-headless && touch /var/tmp/ready
END

# One request puts all of them in the same zone.
echo "Starting $((largest + 1)) $TYPE"
aws ec2 run-instances --count $((largest + 1)) --instance-type "$TYPE" --key-name "$name" \
  --image-id resolve:ssm:/aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-x86_64 \
  --security-group-ids "$group" --user-data "file://$temp/start.sh" \
  --instance-initiated-shutdown-behavior terminate --metadata-options HttpTokens=required \
  --tag-specifications "ResourceType=instance,Tags=[{Key=Name,Value=$name}]" > /dev/null
sleep 5 # New machines do not appear in searches at once.
aws ec2 wait instance-running --instance-ids $(machines InstanceId)

public=($(machines PublicIpAddress))
[[ ${#public[@]} -eq $((largest + 1)) ]] || { echo "Not all machines started" >&2; exit 1; }
coordinator=${public[0]}
tar --no-xattrs -czf "$temp/lib.tgz" -C benchmarks/build/install/benchmarks lib
for host in "${public[@]}"; do
  retry remote "$host" test -e /var/tmp/ready
  retry scp -q -i "$temp/key" -o UserKnownHostsFile="$temp/hosts" "$temp/lib.tgz" "ec2-user@$host:"
  remote "$host" tar -xzf lib.tgz
done
private=$(remote "$coordinator" hostname -I | awk '{print $1}')

{
  echo "Commit: $(git describe --always --dirty)"
  echo "Machine type: $TYPE"
  remote "$coordinator" "lscpu | grep -E 'Model name|^CPU\(s\)|Thread|L[23]'; uname -sr; java -version 2>&1"
} | tee "$results/environment.txt"

# Runs a program on a machine that must keep going if this connection drops, and waits for it.
run_there() {
  local host=$1 command=$2
  retry remote "$host" "pgrep -x java > /dev/null || { rm -f status; nohup sh -c '$command > out 2> err; echo \$? > status' > /dev/null 2>&1 & }"
  while ! remote "$host" test -s status 2> /dev/null; do
    ((SECONDS < MINUTES * 60)) || { echo "Out of time" >&2; return 1; }
    sleep 5
  done
  if [[ "$(retry remote "$host" cat status)" != 0 ]]; then
    retry remote "$host" cat err >&2
    return 1
  fi
}

# Times every job and adds a line for each run to times.csv.
measure() {
  local setup=$1 round=$2 mode=$3
  echo "Round $round: $setup"
  run_there "$coordinator" "java -cp \"lib/*\" $PACKAGE.benchmarks.SpeedupMain $mode"
  retry remote "$coordinator" cat out > "$temp/out"
  sed "s/^/$setup,$round,/" "$temp/out" | tee -a "$results/times.csv"
}

start_workers() {
  for host in "${public[@]:1:$1}"; do
    retry remote "$host" \
      "pgrep -x java > /dev/null || { nohup java -cp 'lib/*' $PACKAGE.worker.WorkerMain $private $PORT > worker.log 2>&1 & }"
  done
}

stop_workers() {
  for host in "${public[@]:1}"; do
    retry remote "$host" "pkill -9 -x java; true"
  done
}

kill_one_during_long_job() {
  until remote "$coordinator" grep -q WORST_OF_LONG err 2> /dev/null; do
    ((SECONDS < MINUTES * 60)) || return 1
    sleep 1
  done
  sleep 8
  remote "${public[1]}" pkill -9 -x java
  # If the job had already finished, nothing was tested.
  if remote "$coordinator" test -s status; then echo "late" > "$temp/late"; fi
}

if [[ "$JMH" == 1 ]]; then
  echo "Running JMH"
  run_there "$coordinator" "java -Dmontecore.results=jmh -cp \"lib/*\" $PACKAGE.benchmarks.BenchmarkMain"
  retry remote "$coordinator" cat jmh/results.json > "$results/jmh.json"
  retry remote "$coordinator" cat out > "$results/jmh.txt"
fi

echo "setup,round,job,seconds,digest" > "$results/times.csv"
for round in $(seq "$ROUNDS"); do
  measure "1 machine" "$round" ""
  if [[ "$SCREENED" == 1 ]]; then measure "1 machine screened" "$round" screened; fi
  for workers in $CLUSTERS; do
    start_workers "$workers"
    measure "$workers workers" "$round" "$PORT"
    stop_workers
  done
  if [[ "$KILL" == 1 && "$largest" -gt 1 ]]; then
    start_workers "$largest"
    retry remote "$coordinator" rm -f err # Left by the previous run.
    kill_one_during_long_job &
    measure "$largest workers and 1 killed" "$round" "$PORT"
    wait $!
    [[ ! -e "$temp/late" ]] || { echo "The worker was killed too late" >&2; exit 1; }
    stop_workers
  fi
done

if [[ -n "$STUDY" ]]; then
  echo "Running the screening study"
  run_there "$coordinator" "java -cp \"lib/*\" $PACKAGE.benchmarks.ScreeningStudyMain $STUDY"
  retry remote "$coordinator" cat out | tee "$results/study.txt"
fi

different=$(tail -n +2 "$results/times.csv" | cut -d, -f3,5 | sort -u | cut -d, -f1 | uniq -d)
[[ -z "$different" ]] || { echo "FAILED: results differ for $different" >&2; exit 1; }
echo "All results are bit-identical"
