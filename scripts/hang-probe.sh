#!/usr/bin/env bash
# Step 4C hang probe. TEST-ONLY. Never used in production builds.
#
# Starts the headless 26.2 server (>=3 dimensions), injects a RuntimeException in ONE world
# thread at a given phase, hard-timeouts, captures thread dumps + watchdog report, saves evidence
# to docs/audit/evidence/<case>/, kills. A timeout = PROVEN hang. A clean crash-report + exit =
# case disproven for that phase. Does not push.
#
# Requires a built `runServer`. `worldthreader.faultInjection.enabled=true` is passed via
# `-Dworldthreader.faultInjection.*`. Production launchers never set it.
set -uo pipefail

PORT="${1:-25580}"
OUTROOT="docs/audit/evidence"
TIMEOUT="${TIMEOUT:-60}"
mkdir -p "$OUTROOT"

run_case() {
    local case="$1" phase="$2"
    local dir="$OUTROOT/$case"; local log="build/hang-probe-$case.log"
    rm -rf "$dir" run/world run/crash-reports/worldthreader-stall-* 2>/dev/null
    mkdir -p "$dir"; echo "eula=true" > run/eula.txt; rm -rf run/world

    JAVA_TOOL_OPTIONS="-Dworldthreader.faultInjection.enabled=true -Dworldthreader.faultInjection.phase=$phase -Dworldthreader.faultInjection.oneShot=true" \
    setsid ./gradlew runServer --no-daemon --console=plain \
        --args="--port $PORT --nogui" \
        > "$log" 2>&1 &
    local pid=$!
    local ready=0
    for _ in $(seq 1 "$TIMEOUT"); do
        grep -q "Done (" "$log" && { ready=1; break; }
        kill -0 "$pid" 2>/dev/null || break
        sleep 1
    done

    # Let it react / hang.
    local result="clean-exit"
    local waited=0
    while kill -0 "$pid" 2>/dev/null; do
        if grep -qE "Crash report|This crash report has been saved|fault injection" "$log"; then
            # still wait for process exit below
        fi
        sleep 1; waited=$((waited+1))
        if [ "$waited" -ge "$TIMEOUT" ]; then result="PROVEN hang (timeout)"; break; fi
    done
    kill -0 "$pid" 2>/dev/null && result="PROVEN hang (timeout)"

    # Capture thread dumps x3, 10s apart, if still alive.
    if kill -0 "$pid" 2>/dev/null; then
        local java_pid
        java_pid=$(pgrep -P "$pid" java 2>/dev/null || true)
        [ -z "$java_pid" ] && java_pid=$(pgrep java | head -1 || true)
        for i in 1 2 3; do
            [ -n "$java_pid" ] && jcmd "$java_pid" Thread.print -l > "$dir/jcmd-thread-print-$i.txt" 2>&1 || true
            [ "$i" -lt 3 ] && sleep 10
        done
    fi

    cp "$log" "$dir/server.log" 2>/dev/null || true
    cp run/crash-reports/worldthreader-stall-*.txt "$dir/" 2>/dev/null || true
    cp run/crash-reports/crash-*.txt "$dir/" 2>/dev/null || true

    kill -TERM -"$pid" 2>/dev/null || true; sleep 2; kill -KILL -"$pid" 2>/dev/null || true
    wait "$pid" 2>/dev/null || true
    echo "$case,$phase,$result,$dir"
}

echo "case,phase,result,evidence_dir"
run_case before-first-barrier before-first-barrier
run_case between-within-tick-barriers between-within-tick-barriers
run_case in-swap-start in-swap-start
run_case in-exclusive-access in-exclusive-access
run_case in-release-level in-release-level
run_case in-reacquire-level in-reacquire-level
