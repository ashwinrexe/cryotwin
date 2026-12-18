#!/usr/bin/env bash
# Default is read-only. --fault exercises one temporary power spike on a running sandbox.
set -euo pipefail
base=${API_URL:-http://localhost:8080}
base=${base%/}/api
if [[ $# -gt 1 || ( $# -eq 1 && $1 != --fault ) ]]; then
  echo 'Usage: API_URL=http://localhost:8080 ./scripts/smoke.sh [--fault]' >&2
  exit 2
fi
command -v jq >/dev/null || { echo 'Install jq to run the smoke checks.' >&2; exit 2; }

api() {
  local path=$1
  shift
  curl -fsS --connect-timeout 10 --max-time 90 "$base/$path" "$@"
}

api health | jq -e '.status == "UP"' >/dev/null
snapshot=$(api sandbox)
jq -e '(.zones | length) == 4 and (.sensors | length) > 0' <<<"$snapshot" >/dev/null
api sensors | jq -e 'length > 0' >/dev/null
api incidents | jq -e 'type == "array"' >/dev/null
csv=$(api incidents/export.csv)
[[ $csv == id,zone_id,sensor_id,* ]]
echo 'PASS health, sandbox, sensors, incidents, CSV'
[[ ${1:-} == --fault ]] || exit 0

jq -e '.control.paused == false and (.activeFaults | length) == 0' <<<"$snapshot" >/dev/null ||
  { echo 'Use an unpaused sandbox with no active faults.' >&2; exit 1; }
zone=$(jq -er 'first(.sensors[] | select(.sensorType == "POWER") | .zoneId)' <<<"$snapshot")
fault=$(api faults/inject -H 'Content-Type: application/json' \
  -d "{\"zoneId\":$zone,\"faultType\":\"POWER_SPIKE\",\"durationSeconds\":60}")
id=$(jq -er '.id' <<<"$fault")
clear_fault() { api "faults/$id/clear" -X POST; }
trap 'clear_fault >/dev/null || true' EXIT
start=$(jq -er '.startedAt' <<<"$fault")

wait_for_event() {
  local state=$1 expected=${2:-null} events event n
  for ((n=0; n<20; n++)); do
    events=$(api "incidents?severity=CRITICAL&state=$state")
    if event=$(jq -er --argjson id "$id" --argjson expected "$expected" \
      'first(.[] | select(.faultScenarioId == $id and ($expected == null or .id == $expected)) | .id)' <<<"$events"); then
      echo "$event"
      return 0
    fi
    sleep 1
  done
  echo "Timed out waiting for $state incident for fault $id" >&2
  return 1
}

incident=$(wait_for_event OPEN)
api "incidents/$incident/acknowledge" -X POST | jq -e '.state == "ACKNOWLEDGED"' >/dev/null
end=$(clear_fault | jq -er '.endedAt')
trap - EXIT
[[ $(wait_for_event RESOLVED "$incident") == "$incident" ]]
api replay -G --data-urlencode "from=$start" --data-urlencode "to=$end" --data-urlencode "zoneId=$zone" |
  jq -e --argjson id "$incident" 'any(.incidents[]; .id == $id) and
    any(.frames[].readings[]; .faultContext == "POWER_SPIKE" and .status == "CRITICAL")' >/dev/null
echo 'PASS power spike, critical alert, acknowledgement, clear, resolution, replay'
