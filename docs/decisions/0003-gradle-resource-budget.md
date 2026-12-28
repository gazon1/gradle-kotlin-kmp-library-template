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

## Current inventory

The repository currently pins Gradle 9.8.1, Kotlin 2.5.0, and AGP 9.4.1. The local mise JDK used
for the verification below is Temurin 21.0.13. `gradle.properties` sets the Gradle daemon heap to
2 GiB, the Kotlin daemon heap to 4 GiB, and enables parallel project execution. No explicit
`org.gradle.workers.max`, Kotlin compiler execution strategy, test fork count, or daemon idle
timeout is configured. Gradle's default is one fork per `Test` task; parallel project execution
can still run more than one test task at once. These are configuration facts, not measured
recommendations.

The verification host reports 16 processors and 62 GiB physical RAM. These host values are
recorded for context only and must not become repository defaults.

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

For each concurrent run, use two already trusted, clean worktrees and retain each command's log,
exit code, and `/usr/bin/time` report. Example for the JVM workload:

```bash
(
  cd "$worktree_a"
  /usr/bin/time -v -o /tmp/kmp-jvm-a.time \
    mise exec -- gradle --max-workers=1 -PciProfileLanes verifyJvmProfile verifyRegressions
) > /tmp/kmp-jvm-a.log 2>&1 &
pid_a=$!
(
  cd "$worktree_b"
  /usr/bin/time -v -o /tmp/kmp-jvm-b.time \
    mise exec -- gradle --max-workers=1 -PciProfileLanes verifyJvmProfile verifyRegressions
) > /tmp/kmp-jvm-b.log 2>&1 &
pid_b=$!
wait "$pid_a"; status_a=$?
wait "$pid_b"; status_b=$?
test "$status_a" -eq 0 && test "$status_b" -eq 0
```

Repeat with worker caps 1 and 2, then use the Android workload and each compiler strategy. Do not
run two builds in the same worktree.

Keep a table with command, worker cap, compiler strategy, daemon/test/Kotlin process counts, peak
aggregate RSS, elapsed time, pressure deltas, swap activity, build result, and observed interactive
responsiveness. Accept a default only when two concurrent builds complete without failures, at
least 20% of physical RAM remains available at peak, and swap does not thrash. If the host cannot
meet that margin, lower the slot or worker count and repeat. Do not use a host already under
sustained memory or I/O pressure as the reference run.

## Verification status

No resource values are marked measured yet. A JVM build and a second Configuration Cache build
have passed, but that does not establish a safe per-build budget. Two fresh worktrees both built
through mise and stored Configuration Cache entries. Their Gradle daemon status showed distinct
PIDs; stopping worktree A stopped its daemon while worktree B's daemon remained alive, and B then
reused its Configuration Cache and stopped cleanly. This proves daemon isolation, but the two
worktree builds themselves were sequential; simultaneous Configuration Cache execution still
needs dedicated verification.

At the latest host snapshot, 10 GiB of 62 GiB RAM was available, swap use was 8 GiB, and I/O
pressure remained sustained. This was not a suitable reference state for measuring worker or
memory budgets. Do not add a worker cap, heap size, compiler strategy or daemon timeout until the
measurements above complete on a suitable host.
