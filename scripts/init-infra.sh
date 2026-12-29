#!/usr/bin/env bash
# Starts PostgreSQL, RabbitMQ, Garage and Redis and creates what the services expect: the databases
# and the buckets. Safe to run again. Replaces the manual "create databases and buckets" steps.
#
#   ./scripts/init-infra.sh
#
# Reads .env (it never writes it): the Garage key must be the one whose encrypted copy is in your
# config repo, so it cannot be generated here.
set -euo pipefail
cd "$(dirname "$0")/.."

DATABASES=(audio_service auth_service engagement_service)
BUCKETS=(music-store music-store-assets)

[ -f .env ] || { echo ".env not found in $(pwd)" >&2; exit 1; }
set -a; . ./.env; set +a
for var in GARAGE_DEFAULT_ACCESS_KEY GARAGE_DEFAULT_SECRET_KEY; do
  [ -n "${!var:-}" ] || { echo "$var is not set in .env" >&2; exit 1; }
done

echo "Starting PostgreSQL, RabbitMQ, Garage and Redis..."
docker compose up -d --wait postgres rabbit-mq garage redis

user="${POSTGRES_USER:-guest}"
for db in "${DATABASES[@]}"; do
  found=$(docker compose exec -T postgres psql -U "$user" -tAc "SELECT 1 FROM pg_database WHERE datname='$db'")
  if [ "$found" != "1" ]; then
    docker compose exec -T postgres psql -U "$user" -c "CREATE DATABASE $db" >/dev/null
    echo "  database $db created"
  fi
done

for bucket in "${BUCKETS[@]}"; do
  # "already exists" is an error to garage, and exactly what a second run should ignore
  docker compose exec -T garage /garage bucket create "$bucket" >/dev/null 2>&1 && echo "  bucket $bucket created" || true
  docker compose exec -T garage /garage bucket allow --read --write --owner "$bucket" --key "$GARAGE_DEFAULT_ACCESS_KEY" >/dev/null
done

echo "Ready. Start the config server and the services from the IDE."
