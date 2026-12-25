#!/bin/sh
set -eu

# Neon PostgreSQL JDBC normalizer for Krikbuzz Live (Render Web Service -> Neon).
# - Accepts explicit JDBC DB_URL (jdbc:postgresql://<neon-host>/<db>?sslmode=require)
# - Or auto-converts raw postgresql:// / postgres:// URIs in DB_URL or DATABASE_URL
# - Strips channel_binding=require if present (improves JDBC compatibility)
# - Never prints credentials or secrets, and never falls back to localhost in prod.

strip_channel_binding() {
  q="$1"
  [ -z "$q" ] && return 0
  cleaned=""
  old_ifs="$IFS"
  IFS='&'
  for part in ${q#\?}; do
    case "$part" in
      channel_binding=*|"") ;;
      *)
        if [ -z "$cleaned" ]; then
          cleaned="$part"
        else
          cleaned="${cleaned}&${part}"
        fi
        ;;
    esac
  done
  IFS="$old_ifs"
  if [ -n "$cleaned" ]; then
    printf '?%s' "$cleaned"
  fi
}

parse_pg_uri() {
  raw="$1"
  rest="${raw#postgresql://}"
  rest="${rest#postgres://}"

  query=""
  case "$rest" in
    *\?*)
      query="$(strip_channel_binding "?${rest#*\?}")"
      rest="${rest%%\?*}"
      ;;
  esac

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
    echo "docker-entrypoint: invalid Neon PostgreSQL URI format (missing database name)" >&2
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
    jdbc:postgresql://*\?*)
      base="${DB_URL%%\?*}"
      q="$(strip_channel_binding "?${DB_URL#*\?}")"
      DB_URL="${base}${q}"
      export DB_URL
      ;;
  esac
elif [ -n "${DATABASE_URL:-}" ]; then
  parse_pg_uri "$DATABASE_URL"
fi

# In prod profile, fail clearly before Spring startup if Neon DB_URL is missing
case ",${SPRING_PROFILES_ACTIVE:-}," in
  *,prod,*)
    if [ -z "${DB_URL:-}" ]; then
      echo "docker-entrypoint: ERROR — DB_URL (Neon PostgreSQL) is required in prod profile." >&2
      exit 1
    fi
    ;;
esac

# Automatically enable Redis profile when Upstash REDIS_URL is configured
if [ -n "${REDIS_URL:-}" ]; then
  case ",${SPRING_PROFILES_ACTIVE:-}," in
    *,redis,*) ;;
    ,,) SPRING_PROFILES_ACTIVE="prod,redis"; export SPRING_PROFILES_ACTIVE ;;
    *) SPRING_PROFILES_ACTIVE="${SPRING_PROFILES_ACTIVE},redis"; export SPRING_PROFILES_ACTIVE ;;
  esac
fi

exec java ${JAVA_OPTS:-} -jar /app/app.jar
