#!/usr/bin/env bash
# Which browser tests run, from what changed (changes.sh) and whether a PR already tested these exact
# files (already-tested.sh). Writes to $GITHUB_OUTPUT:
#   run_e2e=true|false     whether the 4 parts run any test at all
#   quick_checks=true|false
# and one plain sentence about it to the step summary.
# The picture tests never run here (owner, 16 Dec 2026; see CLAUDE.md).
# Reads: ALREADY_TESTED_RUN, DOCS_ONLY, WEB_UNCHANGED (empty = not known).
set -u
out="${GITHUB_OUTPUT:-/dev/stdout}"
summary="${GITHUB_STEP_SUMMARY:-/dev/null}"
run_e2e=true; quick=true

if [ -n "${ALREADY_TESTED_RUN:-}" ]; then
  quick=false; run_e2e=false
  note="After the merge: nothing to run - these exact files already passed every check on the PR"
elif [ "${DOCS_ONLY:-}" = true ]; then
  run_e2e=false
  note="Browser tests skipped - only docs/ or .md files changed"
elif [ "${WEB_UNCHANGED:-}" = true ]; then
  # the Windows app has its own job (Windows app tests); the quick checks still run
  run_e2e=false
  note="Browser tests skipped - only Windows-app or docs files changed since they last passed"
else
  note="Browser tests run (business flows; no picture tests)"
fi

{
  echo "run_e2e=$run_e2e"
  echo "quick_checks=$quick"
} >> "$out"
echo "$note" | tee -a "$summary"
