# Gradle local resource budget

## Current policy

Local `./gw` invocations use at most two Gradle workers and request a 10-minute daemon idle
timeout. Heavy owns the machine-wide slot pool. Set `HEAVY_SLOTS=2` in the machine owner's
environment for the two-build target; do not set a repository-local slot count. CI bypasses both
local wrapper limits and Heavy so each runner keeps its independent budget.

The project still has a 2 GiB Gradle heap, a 4 GiB Kotlin daemon heap, and parallel project
execution in `gradle.properties`. These values predate this measurement and are not validated by
the worker cap. The compiler execution strategy, heap sizes, and final slot/worker pair remain
open until the measurements below pass on a suitable reference host. Do not treat the current
values as a measured budget.

## Reproducible measurement

Record the date, exact Gradle/Kotlin/AGP/JDK versions, CPU count, physical and available RAM, and
the start/end values from `/proc/pressure/{cpu,memory,io}`. Use a clean checkout state and the
same command for every comparison:

```bash
GW_MAX_WORKERS=1 ./gw --info -PciProfileLanes verifyJvmProfile verifyRegressions
GW_MAX_WORKERS=2 ./gw --info -PciProfileLanes verifyJvmProfile verifyRegressions
GW_MAX_WORKERS=1 ./gw -PverifyAndroid verifyAndroidProfile
GW_MAX_WORKERS=2 ./gw -PverifyAndroid verifyAndroidProfile
```

For every command, prefix it with `/usr/bin/time -v` to capture elapsed time and the command
process's peak RSS. While it runs, sample process counts and RSS for Gradle daemons, Kotlin
daemons, test JVMs, and consumer builds with `ps -eo pid,ppid,rss,stat,comm,args`; record the
aggregate process-tree RSS at a regular interval. Capture `/proc/pressure/{cpu,memory,io}` and
`heavy --status` before and during two-build runs. Repeat JVM and Android workloads sequentially,
then with two builds active at once. Compare Kotlin daemon execution with
`-Pkotlin.compiler.execution.strategy=in-process` for the same commands. Confirm the Gradle daemon
exits after ten idle minutes in its private worktree home.

Keep a table with command, worker cap, compiler strategy, daemon/test/Kotlin process counts, peak
aggregate RSS, elapsed time, pressure deltas, swap activity, build result, and observed interactive
responsiveness. Accept a default only when two concurrent builds complete without failures, at
least 20% of physical RAM remains available at peak, and swap does not thrash. If the host cannot
meet that margin, lower the slot or worker count and repeat. Do not use a host already under
sustained memory or I/O pressure as the reference run.

## Verification status

No resource values are marked measured yet. The first wrapper tests verify the configured local
worker and timeout arguments, but they do not prove peak memory or daemon expiry. Real daemon
isolation and concurrent Configuration Cache checks also require the two-worktree integration run
from issue #29.
