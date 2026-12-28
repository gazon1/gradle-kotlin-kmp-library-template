# Gradle local resource budget

## Current policy

Heavy owns machine-wide admission control for local `gw` invocations. The repository does not set
a worker cap or daemon idle timeout: those values require the measurements in this decision.
`HEAVY_SLOTS` is a machine-owner setting, not a repository setting. CI bypasses Heavy and keeps
its independent runner budget.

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
gradle --max-workers=1 --info -PciProfileLanes verifyJvmProfile verifyRegressions
gradle --max-workers=2 --info -PciProfileLanes verifyJvmProfile verifyRegressions
gradle --max-workers=1 --info -PverifyAndroid verifyAndroidProfile
gradle --max-workers=2 --info -PverifyAndroid verifyAndroidProfile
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

No resource values are marked measured yet. A JVM build and a second Configuration Cache build
have passed, but that does not establish a safe per-build budget. The two-worktree cold-start check
also passed; daemon-stop isolation and simultaneous Configuration Cache execution still need
dedicated verification. On the local host used for the current work, swap was effectively full
and memory/I/O pressure was sustained, so it was not a suitable reference host for benchmarking.
Do not add a worker cap, heap size, compiler strategy or daemon timeout until the measurements
above complete on a suitable host.
