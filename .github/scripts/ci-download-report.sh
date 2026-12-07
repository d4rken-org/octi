#!/usr/bin/env bash
# Temporary CI diagnostics: reports which dependency files a job downloaded and which
# Maven Central URLs Gradle logged while the job ran.
#
# Usage:
#   ci-download-report.sh snapshot          before Gradle runs
#   ci-download-report.sh report <label>    after Gradle ran, reads $RUNNER_TEMP/gradle-info.log
#
# The report never fails: it always exits 0, and a count whose input is missing (no snapshot,
# no Gradle log) is reported as "unavailable" instead of 0.
set -u -o pipefail

mode="${1:-}"
label="${2:-${GITHUB_JOB:-unknown job}}"

gradle_home="${GRADLE_USER_HOME:-$HOME/.gradle}"
files_dir="$gradle_home/caches/modules-2/files-2.1"
robolectric_dir="$HOME/.m2/repository/org/robolectric"
init_script="$gradle_home/init.d/d4rken-org-android-setup-maven-mirror.gradle"

state_dir="${RUNNER_TEMP:-${TMPDIR:-/tmp}}"
files_before="$state_dir/download-report-files-2.1.txt"
robolectric_before="$state_dir/download-report-robolectric.txt"
init_state="$state_dir/download-report-mirror-init.txt"
gradle_log="$state_dir/gradle-info.log"

central_hosts='(repo\.maven\.apache\.org|repo1\.maven\.org)'
mirror_host='maven-central\.storage-download\.googleapis\.com'

# Sorted regular files below $1, relative to it; nothing for an absent directory.
list_files() {
  if [[ -d "$1" ]]; then
    (cd -- "$1" && find . -type f -print 2>/dev/null | sed 's|^\./||' | LC_ALL=C sort) || true
  fi
}

snapshot() {
  if list_files "$files_dir" >"$files_before" &&
    list_files "$robolectric_dir" >"$robolectric_before" &&
    { if [[ -f "$init_script" ]]; then echo yes; else echo no; fi; } >"$init_state"; then
    echo "files-2.1: $(wc -l <"$files_before") files, Robolectric: $(wc -l <"$robolectric_before") files, mirror init script: $(cat "$init_state")"
  else
    echo "::warning::Download report snapshot could not be written to $state_dir"
    rm -f -- "$files_before" "$robolectric_before" "$init_state"
  fi
  return 0
}

count_lines() {
  wc -l <"$1" | tr -d ' '
}

count_unique() {
  LC_ALL=C sort -u -- "$1" | wc -l | tr -d ' '
}

# Prints lines of $1 until max_bytes is reached, then a line saying how many were left out.
capped() {
  awk -v max="$2" '
    { n += length($0) + 1; if (n > max) { left++; next } print }
    END { if (left) printf "... %d more not shown\n", left }
  ' "$1"
}

escape_property() {
  local s="$1"
  s="${s//'%'/%25}"
  s="${s//$'\r'/%0D}"
  s="${s//$'\n'/%0A}"
  s="${s//:/%3A}"
  s="${s//,/%2C}"
  printf '%s' "$s"
}

escape_data() {
  local s="$1"
  s="${s//'%'/%25}"
  s="${s//$'\r'/%0D}"
  s="${s//$'\n'/%0A}"
  printf '%s' "$s"
}

details() {
  local title="$1" file="$2" max="$3"
  printf '<details><summary>%s</summary>\n\n```\n' "$title"
  if [[ -s "$file" ]]; then
    capped "$file" "$max"
  else
    echo "(none)"
  fi
  printf '```\n\n</details>\n\n'
}

report() {
  local work
  work="$(mktemp -d "$state_dir/download-report.XXXXXX" 2>/dev/null || mktemp -d 2>/dev/null)"
  if [[ -z "$work" ]]; then
    echo "::warning::Download report could not create a work directory"
    return 0
  fi

  local new_files='unavailable' new_robolectric='unavailable' init_present='unavailable'
  local central_dl='unavailable' central_dl_unique='unavailable'
  local central_missing='unavailable' central_missing_unique='unavailable'
  local central_failed='unavailable' central_failed_unique='unavailable'
  local central_couldnot='unavailable' central_couldnot_unique='unavailable'
  local mirror_dl='unavailable'
  local have_snapshot=false have_log=false

  if [[ -f "$files_before" && -f "$robolectric_before" && -f "$init_state" ]]; then
    have_snapshot=true
    list_files "$files_dir" >"$work/files-now.txt"
    list_files "$robolectric_dir" >"$work/robolectric-now.txt"
    LC_ALL=C comm -13 "$files_before" "$work/files-now.txt" >"$work/files-new.txt"
    LC_ALL=C comm -13 "$robolectric_before" "$work/robolectric-now.txt" >"$work/robolectric-new.txt"
    new_files="$(count_lines "$work/files-new.txt")"
    new_robolectric="$(count_lines "$work/robolectric-new.txt")"
    init_present="$(head -n 1 "$init_state")"
  fi

  if [[ -f "$gradle_log" ]]; then
    have_log=true
    # The init script's own repository listing names Central URLs without requesting them.
    { grep -a -v -F 'Maven Central mirror:' "$gradle_log" || true; } >"$work/log.txt"
    { grep -a -E "^Downloading https://$central_hosts/" "$work/log.txt" || true; } |
      awk '{ sub(/\r$/, ""); print $2 }' >"$work/central-dl.txt"
    { grep -a -o -E "Resource missing\. \[HTTP [A-Z]+: https://$central_hosts/[^] ]*" "$work/log.txt" || true; } |
      sed -E 's/^Resource missing\. \[HTTP [A-Z]+: //' >"$work/central-missing.txt"
    { grep -a -o -E "Failed to get resource: [A-Z]+\. \[HTTP [^:]*: https://$central_hosts/[^] )]*" "$work/log.txt" || true; } |
      sed -E 's/^Failed to get resource: [A-Z]+\. \[HTTP [^:]*: //' >"$work/central-failed.txt"
    { grep -a -o -E "Could not (GET|HEAD) 'https://$central_hosts/[^']*'" "$work/log.txt" || true; } |
      sed -E "s/^Could not (GET|HEAD) '//; s/'\$//" >"$work/central-couldnot.txt"
    mirror_dl="$({ grep -a -c -E "^Downloading https://$mirror_host/" "$work/log.txt" || true; } | head -n 1)"
    central_dl="$(count_lines "$work/central-dl.txt")"
    central_dl_unique="$(count_unique "$work/central-dl.txt")"
    central_missing="$(count_lines "$work/central-missing.txt")"
    central_missing_unique="$(count_unique "$work/central-missing.txt")"
    central_failed="$(count_lines "$work/central-failed.txt")"
    central_failed_unique="$(count_unique "$work/central-failed.txt")"
    central_couldnot="$(count_lines "$work/central-couldnot.txt")"
    central_couldnot_unique="$(count_unique "$work/central-couldnot.txt")"
  fi

  local message
  message="commit ${GITHUB_SHA:-unknown}, run ${GITHUB_RUN_ID:-unknown} attempt ${GITHUB_RUN_ATTEMPT:-unknown}"
  message+="; new files-2.1 files: $new_files"
  message+="; new Robolectric files: $new_robolectric"
  message+="; mirror configured for Gradle and Robolectric: $init_present"
  message+="; Central Downloading entries: $central_dl ($central_dl_unique unique URLs)"
  message+="; Central Resource missing entries: $central_missing ($central_missing_unique unique URLs)"
  message+="; Central Failed to get resource entries: $central_failed ($central_failed_unique unique URLs)"
  message+="; Central Could not GET/HEAD entries: $central_couldnot ($central_couldnot_unique unique URLs)"
  message+="; mirror Downloading entries: $mirror_dl"
  echo "::notice title=$(escape_property "Download report ($label)")::$(escape_data "$message")"

  if [[ -n "${GITHUB_STEP_SUMMARY:-}" ]]; then
    {
      echo "### Download report ($label)"
      echo
      echo "| | |"
      echo "|---|---|"
      echo "| Commit | \`${GITHUB_SHA:-unknown}\` |"
      echo "| Run | ${GITHUB_RUN_ID:-unknown}, attempt ${GITHUB_RUN_ATTEMPT:-unknown} |"
      echo "| New files under files-2.1 | $new_files |"
      echo "| New Robolectric files | $new_robolectric |"
      echo "| Mirror configured for Gradle and Robolectric | $init_present |"
      echo "| Central \`Downloading\` entries (unique URLs) | $central_dl ($central_dl_unique) |"
      echo "| Central \`Resource missing\` entries (unique URLs) | $central_missing ($central_missing_unique) |"
      echo "| Central \`Failed to get resource\` entries (unique URLs) | $central_failed ($central_failed_unique) |"
      echo "| Central \`Could not GET/HEAD\` entries (unique URLs) | $central_couldnot ($central_couldnot_unique) |"
      echo "| Mirror \`Downloading\` entries | $mirror_dl |"
      echo
      echo "The Central counts are the Maven Central URLs Gradle logged at --info, not an exhaustive count of HTTP requests."
      echo "The \`Could not GET/HEAD\` entries are Gradle's final diagnostics and can repeat a request already counted under \`Failed to get resource\`."
      echo "\"Mirror configured\" means the mirror init script was installed at setup, not that a download went through the mirror."
      echo
      if $have_snapshot; then
        details "New files under files-2.1 ($new_files)" "$work/files-new.txt" 500000
        details "New Robolectric files ($new_robolectric)" "$work/robolectric-new.txt" 50000
      else
        echo "No snapshot was taken before Gradle, so the new files are unavailable."
        echo
      fi
      if $have_log; then
        LC_ALL=C sort -- "$work/central-dl.txt" | uniq -c | LC_ALL=C sort -k1,1nr -k2 >"$work/central-dl-counted.txt"
        LC_ALL=C sort -- "$work/central-missing.txt" | uniq -c | LC_ALL=C sort -k1,1nr -k2 >"$work/central-missing-counted.txt"
        LC_ALL=C sort -- "$work/central-failed.txt" | uniq -c | LC_ALL=C sort -k1,1nr -k2 >"$work/central-failed-counted.txt"
        LC_ALL=C sort -- "$work/central-couldnot.txt" | uniq -c | LC_ALL=C sort -k1,1nr -k2 >"$work/central-couldnot-counted.txt"
        details "Central Downloading URLs with their counts ($central_dl_unique)" "$work/central-dl-counted.txt" 150000
        details "Central Resource missing URLs with their counts ($central_missing_unique)" "$work/central-missing-counted.txt" 150000
        details "Central Failed to get resource URLs with their counts ($central_failed_unique)" "$work/central-failed-counted.txt" 150000
        details "Central Could not GET/HEAD URLs with their counts ($central_couldnot_unique)" "$work/central-couldnot-counted.txt" 150000
      else
        echo "No Gradle log was written, so the Central counts are unavailable."
        echo
      fi
    } >>"$GITHUB_STEP_SUMMARY" || echo "::warning::Download report could not write the step summary"
  fi

  rm -rf -- "$work"
  return 0
}

case "$mode" in
  snapshot) snapshot ;;
  report) report ;;
  *) echo "::warning::ci-download-report.sh: unknown mode '$mode', expected snapshot or report" ;;
esac
exit 0
