#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PID_DIR="$SCRIPT_DIR/.agent/tmp/dev-pids"
STOP_DOCKER=false

for arg in "$@"; do
  case "$arg" in
    --with-docker)
      STOP_DOCKER=true
      ;;
    *)
      echo "Usage: ./stop-dev.command [--with-docker]"
      exit 1
      ;;
  esac
done

stop_pid_gracefully() {
  local label="$1"
  local pid="$2"
  if ! kill -0 "$pid" 2>/dev/null; then
    return 0
  fi
  echo "[STOP] Stopping $label (PID $pid)..."
  kill "$pid" 2>/dev/null || true
  local waited=0
  while kill -0 "$pid" 2>/dev/null && [ "$waited" -lt 10 ]; do
    sleep 1
    waited=$((waited + 1))
  done
  if kill -0 "$pid" 2>/dev/null; then
    echo "[FORCE] Killing $label (PID $pid)..."
    kill -9 "$pid" 2>/dev/null || true
  fi
}

echo "=== Stopping Fitness Web Backend microservices ==="

# 1. Stop recorded PID files (including child JVM spawned by mvn spring-boot:run)
if [ -d "$PID_DIR" ]; then
  for pid_file in "$PID_DIR"/*.pid; do
    [ -e "$pid_file" ] || continue
    service_name="$(basename "$pid_file" .pid)"
    pid="$(cat "$pid_file" 2>/dev/null || true)"
    if [ -n "$pid" ]; then
      pid_cmd="$(ps -p "$pid" -o command= 2>/dev/null || true)"
      case "$pid_cmd" in
        *mvn*|*java*)
          # Stop child processes of mvn wrapper first, then mvn itself
          if command -v pgrep >/dev/null 2>&1; then
            for child_pid in $(pgrep -P "$pid" 2>/dev/null || true); do
              stop_pid_gracefully "$service_name child" "$child_pid"
            done
          fi
          stop_pid_gracefully "$service_name" "$pid"
          ;;
      esac
    fi
    rm -f "$pid_file"
  done
fi

# 2. Catch any lingering Spring Boot Java processes listening on the 6 service ports
SERVICE_PORTS=(8080 8083 8082 8081 8761 8888)
if command -v lsof >/dev/null 2>&1; then
  for port in "${SERVICE_PORTS[@]}"; do
    pids="$(lsof -nP -iTCP:"$port" -sTCP:LISTEN -t 2>/dev/null || true)"
    for pid in $pids; do
      proc_name="$(ps -p "$pid" -o comm= 2>/dev/null || true)"
      case "$proc_name" in
        */java|java)
          stop_pid_gracefully "java on port $port" "$pid"
          ;;
      esac
    done
  done
fi

if [ "$STOP_DOCKER" = true ]; then
  echo "=== Stopping Docker containers ==="
  if command -v docker >/dev/null 2>&1 && docker info >/dev/null 2>&1; then
    for container in fitness-user-postgres fitness-activity-rabbitmq fitness-mongo; do
      if docker ps --format '{{.Names}}' | grep -qx "$container"; then
        docker stop "$container" >/dev/null
        echo "[OK] Stopped container $container"
      fi
    done
  else
    echo "[WARN] Docker is not running; skipped container shutdown."
  fi
else
  echo "[INFO] Docker containers kept running for faster restart (use --with-docker to stop them)."
fi

echo "[DONE] All Fitness Web microservices stopped."
