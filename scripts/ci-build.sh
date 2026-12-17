#!/usr/bin/env bash
set -euo pipefail

minecraft=${1:?Minecraft target required}
gradle=(./gradlew)
if [[ "$minecraft" != 1.21.1 ]]; then
  gradle=(./ports/gradlew -p ports "-PguardianTarget=$minecraft")
fi
gradle+=(build --no-daemon --warning-mode all --max-workers=2 --no-parallel)

log=$(mktemp)
trap 'rm -f "$log"' EXIT
if "${gradle[@]}" 2>&1 | tee "$log"; then
  exit 0
else
  status=${PIPESTATUS[0]}
fi

# Refresh once on repository errors. Never rerun tests or publication on failure.
if grep -Eq 'Could not resolve all (files|dependencies|artifacts)' "$log" &&
   grep -Eq 'Could not (find .*\.jar|download |GET |HEAD )' "$log" &&
   ! grep -Eq '^> Task .* FAILED|There were failing tests' "$log"; then
  echo "::warning::Dependency resolution failed for $minecraft. Retrying once with refreshed metadata."
  sleep 15
  # Keep restored caches intact and isolate both dependency and project state.
  retry_dir=$(mktemp -d)
  GRADLE_USER_HOME="$retry_dir/home" "${gradle[@]}" --project-cache-dir "$retry_dir/project" \
    --no-configuration-cache --refresh-dependencies
else
  if (( status == 0 )); then exit 1; fi
  exit "$status"
fi
