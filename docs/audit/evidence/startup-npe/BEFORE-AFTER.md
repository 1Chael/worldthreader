# Startup stress before/after

| | Before | After |
|---|---|---|
| Evidence | `evidence.log` no user action then NPE; `NPE-STACK.txt` | `startup-stress-results.csv`; 20 logs |
| `exclusiveAccess` null NPE | **3/3 world threads** | **0/20** |
| `Uncaught exception ... worldthreader_minecraft` | 3 | **0/20** |
| `slow-construct` fired | real overload; no hook on old | **20/20** `FAULT-INJECT fired` |
| ready `Done (` | server then watchdog crash | **20/20 ready=1** |
| clean `/stop` | no (watchdog `forcibly shutdown`) | **20/20 clean=yes** |
| watchdog `single server tick 60s` | yes | not claimed; handler added |
| runs | 1 real + user evidence | **20** after + 3 real before |
