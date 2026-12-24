#!/bin/sh
# Creates a signing key on the first start if none is configured, so the local setup needs no manual step.
set -eu

key_file=/data/secrets/jwt-secret
if [ -z "${JWT_SECRET:-}" ]; then
    if [ ! -s "$key_file" ]; then
        (umask 077 && head -c 32 /dev/urandom | base64 > "$key_file")
    fi
    JWT_SECRET=$(cat "$key_file")
    export JWT_SECRET
fi

exec java -XX:MaxRAMPercentage=75 -jar /app/app.jar
