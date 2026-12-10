#!/bin/sh
# Render (and Heroku, and Railway) hand the database over as DATABASE_URL in
# postgres://user:password@host:port/dbname form. The JDBC driver cannot read that:
# it needs jdbc:postgresql://host:port/dbname with the credentials passed separately.
# This converts one into the other at startup, so the same image runs locally with
# DB_URL set by hand and in the cloud with nothing set by hand at all.
set -e

if [ -n "$DATABASE_URL" ] && [ -z "$DB_URL" ]; then
  stripped=$(echo "$DATABASE_URL" | sed -e 's#^postgres\(ql\)\?://##')
  credentials=$(echo "$stripped" | sed -e 's#@[^@]*$##')
  hostpart=$(echo "$stripped" | sed -e 's#.*@##')

  DB_USERNAME=$(echo "$credentials" | cut -d: -f1)
  DB_PASSWORD=$(echo "$credentials" | cut -d: -f2-)
  DB_URL="jdbc:postgresql://${hostpart}"

  export DB_URL DB_USERNAME DB_PASSWORD
  echo "Using database host $(echo "$hostpart" | sed -e 's#/.*##')"
fi

# Render sets PORT; locally it is unset and Spring falls back to 8080.
exec java \
  -XX:MaxRAMPercentage=70 \
  -XX:+UseSerialGC \
  -Xss512k \
  -jar /app/app.jar
