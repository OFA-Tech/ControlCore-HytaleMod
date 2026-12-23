#!/usr/bin/env bash
# Runs the strict build on Linux (WSL) on a copy of this checkout, like GitHub's runner does.
set -euo pipefail
repo="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
rsync -a --delete --exclude .git --exclude .gradle --exclude .idea --exclude build --exclude run "$repo/" "$HOME/cc/"
cd "$HOME/cc"
export JAVA_HOME="$HOME/jdk/jdk25"
bash ./gradlew clean build -Pstrict --console=plain
cat build/test-results/test/*.xml | grep -o '<testsuite [^>]*' | awk '
  { for (i = 1; i <= NF; i++) if (split($i, a, "\"") > 1) sum[a[1]] += a[2] }
  END { print "tests " sum["tests="] ", failed " sum["failures="] + sum["errors="] ", skipped " sum["skipped="] }'
