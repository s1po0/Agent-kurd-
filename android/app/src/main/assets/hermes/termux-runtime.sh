#!/data/data/com.termux/files/usr/bin/bash
set -Eeuo pipefail

MODE="${1:-install}"
API_KEY="${API_KEY:-}"
PREFIX="${PREFIX:-/data/data/com.termux/files/usr}"
HERMES_HOME="${HERMES_HOME:-$HOME/.hermes}"
APT_KEY="$PREFIX/etc/apt/keyrings/hermes-agent.asc"
APT_SOURCE="$PREFIX/etc/apt/sources.list.d/hermes-agent.list"
HERMES_ROOT="$PREFIX/lib/hermes-agent"
HERMES_PYTHON="$HERMES_ROOT/venv/bin/python"
HERMES_UV="$HERMES_ROOT/tools/uv/data/data/com.termux/files/usr/bin/uv"
MODEL="qwen3:1.7b"

mkdir -p "$HERMES_HOME/logs"
chmod 700 "$HERMES_HOME"
exec >>"$HERMES_HOME/logs/kurd-agent-runtime.log" 2>&1

fail() { echo "KURD_AGENT_HERMES_ERROR: $*" >&2; exit 1; }
[[ "$(uname -m)" == "aarch64" ]] || fail "Hermes Termux runtime currently supports ARM64 phones only."

start_ollama() {
  if ! pgrep -f "$PREFIX/bin/ollama serve" >/dev/null 2>&1; then
    mkdir -p "$HOME/.ollama"
    nohup env OLLAMA_HOST=127.0.0.1:11434 OLLAMA_CONTEXT_LENGTH=4096 OLLAMA_NUM_PARALLEL=1 \
      "$PREFIX/bin/ollama" serve > "$HOME/.ollama/kurd-agent.log" 2>&1 </dev/null &
    echo $! > "$HOME/.ollama/kurd-agent.pid"
  fi
  for _ in $(seq 1 90); do
    if curl -fsS http://127.0.0.1:11434/api/tags >/dev/null 2>&1; then return 0; fi
    sleep 2
  done
  fail "Ollama did not start. Check ~/.ollama/kurd-agent.log and phone memory/storage."
}

if [[ "$MODE" == "stop" ]]; then
  stop_owned_process() {
    local pid_file="$1" expected="$2" pid="" cmdline=""
    [[ -f "$pid_file" ]] || return 0
    pid="$(cat "$pid_file" 2>/dev/null || true)"
    if [[ "$pid" =~ ^[0-9]+$ ]] && kill -0 "$pid" 2>/dev/null; then
      cmdline="$(tr '\0' ' ' < "/proc/$pid/cmdline" 2>/dev/null || true)"
      if [[ "$cmdline" == *"$expected"* ]]; then kill "$pid" 2>/dev/null || true; fi
    fi
    rm -f "$pid_file"
  }
  stop_owned_process "$HERMES_HOME/kurd-agent-gateway.pid" "hermes_cli.main gateway run"
  stop_owned_process "$HOME/.ollama/kurd-agent.pid" "ollama serve"
  echo "KURD_AGENT_HERMES_STOPPED: Kurd Agent's Hermes and Ollama processes were stopped."
  exit 0
fi

if [[ "$MODE" == "start" ]]; then
  [[ "$API_KEY" =~ ^[A-Fa-f0-9]{48,64}$ ]] || fail "Saved local Hermes key is missing. Run setup again."
  start_ollama
  [[ -x "$HERMES_PYTHON" ]] || fail "Hermes runtime has not been installed yet."
  if ! pgrep -f 'hermes_cli.main gateway run' >/dev/null 2>&1; then
    nohup env API_SERVER_ENABLED=true API_SERVER_HOST=127.0.0.1 API_SERVER_PORT=8642 \
      API_SERVER_KEY="$API_KEY" HERMES_HOME="$HERMES_HOME" \
      "$HERMES_PYTHON" -m hermes_cli.main gateway run \
      > "$HERMES_HOME/logs/kurd-agent-gateway.log" 2>&1 </dev/null &
    echo $! > "$HERMES_HOME/kurd-agent-gateway.pid"
  fi
  echo "KURD_AGENT_HERMES_STARTED: Local Hermes gateway launched."
  exit 0
fi

[[ "$MODE" == "install" ]] || fail "Unknown runtime command."
[[ "$API_KEY" =~ ^[A-Fa-f0-9]{48,64}$ ]] || fail "Invalid generated API key. Restart setup from Kurd Agent."

printf '\nKurd Agent: preparing the phone-local runtime in the background.\n'
pkg update -y
pkg install -y curl gnupg clang make pkg-config ollama
mkdir -p "$PREFIX/etc/apt/keyrings" "$PREFIX/etc/apt/sources.list.d"
curl -fsSL https://hermes-assets.nousresearch.com/releases/termux/canary/key.asc -o "$APT_KEY"
FINGERPRINT="$(gpg --show-keys --with-colons "$APT_KEY" | awk -F: '$1=="fpr" {print toupper($10); exit}')"
[[ "$FINGERPRINT" == "C572B5FDD1A29CCFA9A912B6840B0848E139156D" ]] || fail "Hermes repository signing-key fingerprint did not match; installation stopped."
printf '%s\n' "deb [signed-by=$APT_KEY] https://hermes-assets.nousresearch.com/releases/termux/canary hermes-canary main" > "$APT_SOURCE"
pkg update -y
pkg install -y hermes-agent
[[ -x "$HERMES_PYTHON" ]] || fail "The signed Hermes package installed but its runtime files are missing."

# The current official Termux payload omits aiohttp, so its API Server can silently fail to load.
# Build the API-server wheels in the packaged Python environment; no cloud API credentials are used.
[[ -x "$HERMES_UV" ]] || fail "Hermes bundled uv installer was not found; see the README troubleshooting steps."
AIOHTTP_NO_EXTENSIONS=1 MULTIDICT_NO_EXTENSIONS=1 YARL_NO_EXTENSIONS=1 \
FROZENLIST_NO_EXTENSIONS=1 PROPCACHE_NO_EXTENSIONS=1 UV_LINK_MODE=copy \
  "$HERMES_UV" pip install --python "$HERMES_PYTHON" \
  --no-binary-package aiohttp --no-binary-package yarl --no-binary-package multidict \
  --no-binary-package frozenlist --no-binary-package propcache \
  "aiohttp==3.14.3" "yarl==1.24.5" "multidict==6.7.1" \
  "frozenlist==1.8.0" "propcache==0.5.2" "aiosignal==1.4.0" \
  "attrs==26.1.0" "aiohappyeyeballs==2.7.1"
"$HERMES_PYTHON" -c 'from aiohttp import web; print("Hermes API dependency ready", web.__name__)' || fail "Hermes API server dependency could not be built on this phone."

mkdir -p "$HERMES_HOME/logs"
chmod 700 "$HERMES_HOME"
if [[ -f "$HERMES_HOME/config.yaml" ]]; then
  cp "$HERMES_HOME/config.yaml" "$HERMES_HOME/config.yaml.kurd-agent-backup.$(date +%s)"
fi
cat > "$HERMES_HOME/config.yaml" <<'YAML'
model:
  default: qwen3:1.7b
  provider: custom
  base_url: http://127.0.0.1:11434/v1
  api_key: ollama
  context_length: 4096

approvals:
  mode: manual
  timeout: 300
  unattended_mode: deny
  cron_mode: deny
  single_query_mode: deny

memory:
  write_approval: true

skills:
  write_approval: true
YAML
if [[ -f "$HERMES_HOME/.env" ]]; then
  sed -i '/^API_SERVER_ENABLED=/d;/^API_SERVER_HOST=/d;/^API_SERVER_PORT=/d;/^API_SERVER_KEY=/d' "$HERMES_HOME/.env"
fi
cat >> "$HERMES_HOME/.env" <<ENV
API_SERVER_ENABLED=true
API_SERVER_HOST=127.0.0.1
API_SERVER_PORT=8642
API_SERVER_KEY=$API_KEY
ENV
chmod 600 "$HERMES_HOME/.env"

start_ollama
if ! curl -fsS http://127.0.0.1:11434/api/tags | grep -q 'qwen3:1.7b'; then
  echo "Downloading local inference model $MODEL (large download; exact size may vary)..."
  ollama pull "$MODEL"
fi

if ! pgrep -f 'hermes_cli.main gateway run' >/dev/null 2>&1; then
  nohup env API_SERVER_ENABLED=true API_SERVER_HOST=127.0.0.1 API_SERVER_PORT=8642 \
    API_SERVER_KEY="$API_KEY" HERMES_HOME="$HERMES_HOME" \
    "$HERMES_PYTHON" -m hermes_cli.main gateway run \
    > "$HERMES_HOME/logs/kurd-agent-gateway.log" 2>&1 </dev/null &
  echo $! > "$HERMES_HOME/kurd-agent-gateway.pid"
fi
for _ in $(seq 1 90); do
  if curl -fsS -H "Authorization: Bearer $API_KEY" http://127.0.0.1:8642/health >/dev/null 2>&1; then
    echo "KURD_AGENT_HERMES_READY: Hermes Agent with local Ollama is ready. Return to Kurd Agent."
    exit 0
  fi
  sleep 2
done
fail "Hermes gateway did not become ready. Read ~/.hermes/logs/kurd-agent-gateway.log; this Termux upstream build may need a fix."
