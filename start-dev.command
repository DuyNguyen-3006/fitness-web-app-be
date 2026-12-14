#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR"

LOG_DIR="$SCRIPT_DIR/.agent/tmp/dev-logs"
PID_DIR="$SCRIPT_DIR/.agent/tmp/dev-pids"
mkdir -p "$LOG_DIR" "$PID_DIR"

# --- Resolve Java 21 ---
resolve_java() {
  if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    return 0
  fi
  local local_jdk
  local_jdk="$(ls -d "$HOME"/.local/jdks/jdk-21*/Contents/Home 2>/dev/null | head -n 1 || true)"
  if [ -n "$local_jdk" ] && [ -x "$local_jdk/bin/java" ]; then
    export JAVA_HOME="$local_jdk"
    return 0
  fi
  if command -v /usr/libexec/java_home >/dev/null 2>&1; then
    local sys_jdk
    sys_jdk="$(/usr/libexec/java_home -v 21 2>/dev/null || true)"
    if [ -n "$sys_jdk" ] && [ -x "$sys_jdk/bin/java" ]; then
      export JAVA_HOME="$sys_jdk"
      return 0
    fi
  fi
  echo "[ERROR] Java 21 not found. Set JAVA_HOME or install JDK 21."
  exit 1
}

# --- Resolve Maven ---
resolve_maven() {
  if command -v mvn >/dev/null 2>&1; then
    MVN_BIN="$(command -v mvn)"
    return 0
  fi
  if [ -x "$HOME/.local/maven/bin/mvn" ]; then
    export PATH="$HOME/.local/maven/bin:$PATH"
    MVN_BIN="$HOME/.local/maven/bin/mvn"
    return 0
  fi
  echo "[ERROR] Maven (mvn) not found. Install Maven 3.9+ or add it to PATH."
  exit 1
}

wait_for_port() {
  local name="$1"
  local host="$2"
  local port="$3"
  local timeout="${4:-60}"
  local elapsed=0
  while ! nc -z "$host" "$port" >/dev/null 2>&1; do
    sleep 1
    elapsed=$((elapsed + 1))
    if [ "$elapsed" -ge "$timeout" ]; then
      echo "[ERROR] Timed out waiting for $name ($host:$port) after ${timeout}s."
      return 1
    fi
  done
  echo "[OK] $name is listening on $host:$port"
}

wait_for_http() {
  local name="$1"
  local url="$2"
  local timeout="${3:-90}"
  local pid_file="${4:-}"
  local log_file="${5:-}"
  local elapsed=0
  while true; do
    local code
    code="$(curl -s -o /dev/null -w "%{http_code}" "$url" 2>/dev/null || true)"
    if [ -n "$code" ] && [ "$code" != "000" ] && [ "$code" -lt 500 ] 2>/dev/null; then
      echo "[OK] $name ready ($url -> HTTP $code)"
      return 0
    fi
    if [ -n "$pid_file" ] && [ -f "$pid_file" ]; then
      local pid
      pid="$(cat "$pid_file")"
      if ! kill -0 "$pid" 2>/dev/null; then
        echo "[ERROR] $name process (PID $pid) exited prematurely. Last 30 log lines:"
        [ -n "$log_file" ] && tail -n 30 "$log_file" || true
        return 1
      fi
    fi
    sleep 2
    elapsed=$((elapsed + 2))
    if [ "$elapsed" -ge "$timeout" ]; then
      echo "[ERROR] Timed out waiting for $name ($url) after ${timeout}s."
      [ -n "$log_file" ] && tail -n 20 "$log_file" || true
      return 1
    fi
  done
}

start_docker_infra() {
  if ! command -v docker >/dev/null 2>&1; then
    echo "[ERROR] Docker CLI not found. Please install and start Docker Desktop."
    exit 1
  fi
  if ! docker info >/dev/null 2>&1; then
    echo "[ERROR] Docker daemon is not running. Please open Docker Desktop first."
    exit 1
  fi

  echo "=== 1/3 Starting Docker infrastructure (Postgres, RabbitMQ, MongoDB) ==="
  if docker ps -a --format '{{.Names}}' | grep -qx 'fitness-user-postgres'; then
    docker start fitness-user-postgres >/dev/null
  else
    POSTGRES_PASSWORD="${POSTGRES_PASSWORD:-postgres}" docker compose -f "$SCRIPT_DIR/user-service/docker-compose.yml" up -d
  fi

  if docker ps -a --format '{{.Names}}' | grep -qx 'fitness-activity-rabbitmq'; then
    docker start fitness-activity-rabbitmq >/dev/null
  else
    docker compose -f "$SCRIPT_DIR/activity-service/docker-compose.yml" up -d
  fi

  if docker ps -a --format '{{.Names}}' | grep -qx 'fitness-mongo'; then
    docker start fitness-mongo >/dev/null
  else
    docker run -d --name fitness-mongo --restart unless-stopped -p 27017:27017 -v fitness_mongo_data:/data/db mongo:7 >/dev/null
  fi

  wait_for_port "PostgreSQL" 127.0.0.1 5433 30
  wait_for_port "RabbitMQ" 127.0.0.1 5672 40
  wait_for_port "MongoDB" 127.0.0.1 27017 30
}

MVN_FLAGS=(-B -ntp)
for arg in "$@"; do
  case "$arg" in
    --offline|-o)
      MVN_FLAGS=(-o -B -ntp)
      ;;
    *)
      echo "Usage: ./start-dev.command [--offline]"
      exit 1
      ;;
  esac
done

install_shared_modules() {
  echo "=== 2/3 Installing root POM and common module ==="
  "$MVN_BIN" "${MVN_FLAGS[@]}" -N install >/dev/null
  "$MVN_BIN" "${MVN_FLAGS[@]}" -pl common install -DskipTests >/dev/null
  echo "[OK] Shared modules installed to local Maven repo."
}

configure_local_mongo_defaults() {
  local activity_env="$SCRIPT_DIR/activity-service/src/main/java/com/fitness/activity_service/atlas-credentials.env"
  local ai_env="$SCRIPT_DIR/ai-service/ai-credentials.env"
  if [ -z "${MONGODB_URI:-}" ] && [ ! -f "$activity_env" ]; then
    export MONGODB_URI="mongodb://127.0.0.1:27017"
    echo "[INFO] MONGODB_URI not set and no atlas-credentials.env found -> using local MongoDB ($MONGODB_URI)"
  fi
  if [ -z "${AI_MONGODB_URI:-}" ] && [ ! -f "$ai_env" ]; then
    export AI_MONGODB_URI="mongodb://127.0.0.1:27017"
    echo "[INFO] AI_MONGODB_URI not set and no ai-credentials.env found -> using local MongoDB ($AI_MONGODB_URI)"
  fi
}

start_service() {
  local name="$1"
  local port="$2"
  local module="$3"
  local extra_args="${4:-}"
  local log_file="$LOG_DIR/${name}.log"
  local pid_file="$PID_DIR/${name}.pid"

  if nc -z 127.0.0.1 "$port" >/dev/null 2>&1; then
    rm -f "$pid_file"
    echo "[SKIP] $name already listening on port $port"
    return 0
  fi

  echo "[START] Launching $name on port $port (log: .agent/tmp/dev-logs/${name}.log)..."
  if [ -n "$extra_args" ]; then
    nohup "$MVN_BIN" "${MVN_FLAGS[@]}" -pl "$module" spring-boot:run \
      -Dspring-boot.run.arguments="$extra_args" \
      >"$log_file" 2>&1 &
  else
    nohup "$MVN_BIN" "${MVN_FLAGS[@]}" -pl "$module" spring-boot:run \
      >"$log_file" 2>&1 &
  fi
  echo $! >"$pid_file"
}

resolve_java
export PATH="$JAVA_HOME/bin:$PATH"
resolve_maven

echo "Using JAVA_HOME=$JAVA_HOME"
echo "Using MVN_BIN=$MVN_BIN"

start_docker_infra
configure_local_mongo_defaults
install_shared_modules

echo "=== 3/3 Starting Spring Boot microservices ==="
start_service "configserver" 8888 "configserver"
wait_for_http "configserver" "http://127.0.0.1:8888/user-service/default" 90 "$PID_DIR/configserver.pid" "$LOG_DIR/configserver.log"

start_service "server-eureka" 8761 "server-eureka"
wait_for_http "server-eureka" "http://127.0.0.1:8761/" 90 "$PID_DIR/server-eureka.pid" "$LOG_DIR/server-eureka.log"

start_service "user-service" 8081 "user-service" "--spring.application.name=user-service --spring.config.import=optional:configserver:http://localhost:8888"
start_service "activity-service" 8082 "activity-service" "--spring.application.name=activity-service --spring.config.import=optional:configserver:http://localhost:8888"
start_service "ai-service" 8083 "ai-service"
start_service "api-gateway" 8080 "api-gateway"

wait_for_http "user-service" "http://127.0.0.1:8081/v3/api-docs" 120 "$PID_DIR/user-service.pid" "$LOG_DIR/user-service.log"
wait_for_http "activity-service" "http://127.0.0.1:8082/v3/api-docs" 120 "$PID_DIR/activity-service.pid" "$LOG_DIR/activity-service.log"
wait_for_http "ai-service" "http://127.0.0.1:8083/v3/api-docs" 120 "$PID_DIR/ai-service.pid" "$LOG_DIR/ai-service.log"
wait_for_http "api-gateway" "http://127.0.0.1:8080/swagger-ui.html" 120 "$PID_DIR/api-gateway.pid" "$LOG_DIR/api-gateway.log"

echo ""
echo "=========================================================="
echo " Fitness Web Backend is UP!"
echo "=========================================================="
echo " - Gateway Swagger UI : http://localhost:8080/swagger-ui.html"
echo " - Eureka Dashboard   : http://localhost:8761"
echo " - Config Server      : http://localhost:8888"
echo " - RabbitMQ Console   : http://localhost:15672 (guest / guest)"
echo " - Logs directory     : $LOG_DIR"
echo " - To stop all        : ./stop-dev.command (add --with-docker to stop DBs)"
echo "=========================================================="
