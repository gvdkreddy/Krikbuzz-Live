#!/bin/sh
set -eu

# Auto-derive Spring JDBC settings (DB_URL, DB_USERNAME, DB_PASSWORD) from:
#   1. Explicit DB_URL (unchanged if already jdbc:postgresql://...)
#   2. Render Blueprint DB_HOST / DB_PORT / DB_NAME / DB_USER / DB_PASSWORD
#   3. Raw DATABASE_URL (postgresql://user:pass@host[:port]/db?params or postgres://...)
# Never prints credentials or secrets.

parse_pg_uri() {
  raw="$1"
  rest="${raw#postgresql://}"
  rest="${rest#postgres://}"

  # Split query string if present
  query=""
  case "$rest" in
    *\?*)
      query="?${rest#*\?}"
      rest="${rest%%\?*}"
      ;;
  esac

  # Split optional user:pass@ prefix
  creds=""
  hostport_db="$rest"
  case "$rest" in
    *@*)
      creds="${rest%@*}"
      hostport_db="${rest##*@}"
      ;;
  esac

  hostport="${hostport_db%%/*}"
  dbname="${hostport_db#*/}"
  if [ "$hostport" = "$hostport_db" ] || [ -z "$dbname" ]; then
    echo "docker-entrypoint: invalid PostgreSQL URI format (missing database name)" >&2
    exit 1
  fi

  case "$hostport" in
    *:*)
      pg_host="${hostport%%:*}"
      pg_port="${hostport##*:}"
      ;;
    *)
      pg_host="$hostport"
      pg_port="5432"
      ;;
  esac

  DB_URL="jdbc:postgresql://${pg_host}:${pg_port}/${dbname}${query}"
  export DB_URL

  if [ -n "$creds" ]; then
    uri_user="${creds%%:*}"
    if [ -z "${DB_USERNAME:-}" ] && [ -n "$uri_user" ]; then
      DB_USERNAME="$uri_user"
      export DB_USERNAME
    fi
    case "$creds" in
      *:*)
        uri_pass="${creds#*:}"
        if [ -z "${DB_PASSWORD:-}" ] && [ -n "$uri_pass" ]; then
          DB_PASSWORD="$uri_pass"
          export DB_PASSWORD
        fi
        ;;
    esac
  fi
}

if [ -n "${DB_URL:-}" ]; then
  case "$DB_URL" in
    postgres://*|postgresql://*)
      parse_pg_uri "$DB_URL"
      ;;
  esac
elif [ -n "${DB_HOST:-}" ] && [ -n "${DB_NAME:-}" ]; then
  DB_URL="jdbc:postgresql://${DB_HOST}:${DB_PORT:-5432}/${DB_NAME}"
  export DB_URL
  if [ -z "${DB_USERNAME:-}" ] && [ -n "${DB_USER:-}" ]; then
    DB_USERNAME="$DB_USER"
    export DB_USERNAME
  fi
elif [ -n "${DATABASE_URL:-}" ]; then
  parse_pg_uri "$DATABASE_URL"
fi

# Activate Redis profile automatically if REDIS_URL is provided and profile is unset/prod-only
if [ -n "${REDIS_URL:-}" ]; then
  case ",${SPRING_PROFILES_ACTIVE:-}," in
    *,redis,*) ;;
    ,,) SPRING_PROFILES_ACTIVE="prod,redis"; export SPRING_PROFILES_ACTIVE ;;
    *) SPRING_PROFILES_ACTIVE="${SPRING_PROFILES_ACTIVE},redis"; export SPRING_PROFILES_ACTIVE ;;
  esac
fi

exec java ${JAVA_OPTS:-} -jar /app/app.jar
