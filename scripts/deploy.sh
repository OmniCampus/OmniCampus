#!/usr/bin/env bash
# Deploys one published version on the machine it runs on (SCRUM-20, QA Manual 4.2). The deploy job of the CI workflow
# runs it on the course VM; it can also be run by hand there.
#
# It starts the version IMAGE_TAG, waits until the platform is healthy and checks it as a user would: the web page, a
# login and the terminals. If any of that fails, it goes back to the last version that passed and ends with an error.
#
# Needs: IMAGE_TAG, DB_PASSWORD, APP_JWT_SECRET, DEMO_PASSWORD, GRAFANA_ADMIN_PASSWORD and, unless
# PAYMENTS_PROVIDER=simulated, STRIPE_SECRET_KEY.
# Optional: PAYMENTS_PROVIDER (stripe by default), APP_URL, COMPOSE_EXTRA (one more compose file), STATE_DIR (where
# the last good version is remembered), HEALTH_ATTEMPTS (5 seconds each).
set -euo pipefail
cd "$(dirname "$0")/.."

APP_URL="${APP_URL:-http://localhost}"
STATE_DIR="${STATE_DIR:-$HOME/.omnicampus}"
HEALTH_ATTEMPTS="${HEALTH_ATTEMPTS:-36}"
DEMO_OPERATOR="sofia.martins@uvs.example"
PAYMENTS_PROVIDER="${PAYMENTS_PROVIDER:-stripe}"
export PAYMENTS_PROVIDER
IMAGES=(ghcr.io/omnicampus/omnicampus-app ghcr.io/omnicampus/omnicampus-simulator)

missing=()
required=(IMAGE_TAG DB_PASSWORD APP_JWT_SECRET DEMO_PASSWORD GRAFANA_ADMIN_PASSWORD)
if [ "$PAYMENTS_PROVIDER" = stripe ]; then
  required+=(STRIPE_SECRET_KEY)
fi
for name in "${required[@]}"; do
  [ -n "${!name:-}" ] || missing+=("$name")
done
if [ "${#missing[@]}" -gt 0 ]; then
  echo "::error::not set: ${missing[*]} (repository secrets, see docs/deployment.md)"
  exit 1
fi

# `ports: !reset []` in the production override needs Docker Compose 2.24.4 or later.
compose_version=$(docker compose version --short 2>/dev/null || true)
if [ -z "$compose_version" ] || [ "$(printf '%s\n%s\n' "2.24.4" "$compose_version" | sort -V | head -n 1)" != "2.24.4" ]; then
  echo "::error::Docker Compose 2.24.4 or later is required (found '${compose_version:-none}'), see docs/deployment.md"
  exit 1
fi

compose=(docker compose -p omnicampus -f docker-compose.yml -f docker-compose.prod.yml)
if [ -n "${COMPOSE_EXTRA:-}" ]; then
  compose+=(-f "$COMPOSE_EXTRA")
fi

note() {
  echo "$1"
  if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
    echo "$1" >> "$GITHUB_STEP_SUMMARY"
  fi
}

# Flyway migrates the schema when the platform starts. Single-file bind mounts keep the old inode when a
# checkout replaces the file, so compose does not notice config changes: force those containers.
start() {
  IMAGE_TAG="$1" "${compose[@]}" up -d --no-build --remove-orphans
  IMAGE_TAG="$1" "${compose[@]}" up -d --no-build --force-recreate --no-deps \
    proxy prometheus blackbox-exporter grafana
}

healthy() {
  local attempt
  for attempt in $(seq 1 "$HEALTH_ATTEMPTS"); do
    if curl -fsS -m 5 "$APP_URL/actuator/health" 2>/dev/null | grep -q '"status":"UP"'; then
      echo "healthy after $attempt checks"
      return 0
    fi
    sleep 5
  done
  echo "not healthy after $HEALTH_ATTEMPTS checks"
  return 1
}

# The password goes through standard input, so it never shows in the list of processes.
smoke() {
  local password answer token
  curl -fsS -m 10 "$APP_URL/" | grep -q '<div id="root"' || { echo "the web page is not served"; return 1; }
  password=$(printf '%s' "$DEMO_PASSWORD" | sed 's/\\/\\\\/g; s/"/\\"/g')
  answer=$(printf '{"email":"%s","password":"%s"}' "$DEMO_OPERATOR" "$password" \
    | curl -fsS -m 10 -H 'Content-Type: application/json' --data-binary @- "$APP_URL/api/auth/login") \
    || { echo "the demo operator cannot log in"; return 1; }
  token=$(printf '%s' "$answer" | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')
  printf 'header = "Authorization: Bearer %s"\n' "$token" | curl -fsS -m 10 -K - "$APP_URL/api/terminals" \
    | grep -q '"id"' || { echo "no terminal is listed: the demo data is missing"; return 1; }
  echo "page, login and terminals answer"
}

previous=$(cat "$STATE_DIR/deployed-tag" 2>/dev/null || true)
IMAGE_TAG="$IMAGE_TAG" "${compose[@]}" pull app simulator
# The pinned third-party images only need pulling when missing (Docker Hub rate limits do not block deploys).
IMAGE_TAG="$IMAGE_TAG" "${compose[@]}" pull --policy missing proxy prometheus blackbox-exporter grafana

if start "$IMAGE_TAG" && healthy && smoke; then
  mkdir -p "$STATE_DIR"
  echo "$IMAGE_TAG" > "$STATE_DIR/deployed-tag"
  # Every merge brings two images: only this version and the one before it are kept on the disk.
  for image in "${IMAGES[@]}"; do
    docker images --format '{{.Repository}}:{{.Tag}}' "$image" \
      | grep -vxF -e "$image:$IMAGE_TAG" -e "$image:${previous:-$IMAGE_TAG}" | xargs -r docker rmi || true
  done
  note "### Deployed \`$IMAGE_TAG\`: healthy, and the page, the login and the terminals answer"
  exit 0
fi

"${compose[@]}" ps || true
"${compose[@]}" logs --tail 200 app || true
if [ -z "$previous" ] || [ "$previous" = "$IMAGE_TAG" ]; then
  echo "::error::$IMAGE_TAG failed and there is no earlier version to go back to"
  exit 1
fi
if start "$previous" && healthy; then
  note "### \`$IMAGE_TAG\` failed: back on \`$previous\`"
  echo "::error::$IMAGE_TAG failed; the VM runs $previous again"
else
  echo "::error::$IMAGE_TAG failed, and so did going back to $previous"
fi
exit 1
