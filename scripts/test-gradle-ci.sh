#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cat > "$work/sleep" <<'SH'
#!/usr/bin/env bash
printf '%s\n' "$1" >> "$DELAYS"
SH
cat > "$work/fake" <<'SH'
#!/usr/bin/env bash
printf '%s\n' "${ASTERION_CENTRAL_ENDPOINT:-default}" >> "$ENDPOINTS"
n=$(cat "$COUNT")
n=$((n + 1)); printf '%s\n' "$n" > "$COUNT"
case "$1" in
    eventual) if (( n == 3 )); then exit 0; fi ;;
    exhausted) ;;
    compilation) echo 'e: Unresolved reference'; exit 7 ;;
    other429) echo 'https://other.invalid: Received status code 429 from server'; exit 8 ;;
    success) exit 0 ;;
    *) exit 99 ;;
esac
printf '%s\n' "Could not GET 'https://repo.maven.apache.org/maven2/example.pom'. Received status code 429 from server: Too Many Requests"
exit 9
SH
chmod +x "$work/sleep" "$work/fake"
export PATH="$work:$PATH" COUNT="$work/count" DELAYS="$work/delays" ENDPOINTS="$work/endpoints"
unset ASTERION_CENTRAL_ENDPOINT
check() {
    local mode=$1 expected=$2 attempts=$3 delays=$4 status=0
    printf '0\n' > "$COUNT"; : > "$DELAYS"; : > "$ENDPOINTS"
    bash "$root/gradle-ci.sh" "$work/fake" "$mode" > "$work/log" 2>&1 || status=$?
    [[ $status == "$expected" && $(cat "$COUNT") == "$attempts" && $(paste -sd, "$DELAYS") == "$delays" ]] || { cat "$work/log"; return 1; }
    if (( attempts == 3 )); then [[ $(paste -sd, "$ENDPOINTS") == default,repo1,default ]]; fi
    printf 'PASS %s\n' "$mode"
}
check success 0 1 ''
check eventual 0 3 '60,120'
check exhausted 9 3 '60,120'
check compilation 7 1 ''
check other429 8 1 ''
