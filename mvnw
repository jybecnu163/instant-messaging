#!/usr/bin/env sh
set -e

MAVEN_CMD=$(find "$HOME/.m2/wrapper/dists" -name mvn -type f 2>/dev/null | sort -r | head -n 1 || true)
if [ -n "$MAVEN_CMD" ]; then
  exec "$MAVEN_CMD" "$@"
fi

if command -v mvn >/dev/null 2>&1; then
  exec mvn "$@"
fi

echo "Maven not found. Please install Maven 3.9+." >&2
exit 1
