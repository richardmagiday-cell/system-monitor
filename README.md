# System Monitor

A terminal dashboard for your machine, written in Java. It shows live CPU (total and per core),
memory, swap, network throughput, disk usage and the busiest processes, with sparkline history.
You can add alert rules such as `cpu > 90% for 30s`. Metrics come from
[OSHI](https://github.com/oshi/oshi), so the same jar runs on Windows, Linux and macOS.

## Run it

You need Java 17 or newer. The Maven Wrapper downloads Maven.

```bash
./mvnw package                     # Windows: mvnw.cmd package
java -jar target/sysmon.jar        # live dashboard; Ctrl+C to quit
java -jar target/sysmon.jar -a "cpu > 90% for 30s" -a "disk:/ > 90%" -a "net.rx > 50MiB/s for 10s"
java -jar target/sysmon.jar --once                # one sample as text (exit status 1 if an alert fires)
java -jar target/sysmon.jar --once --json         # ...or as JSON for scripts
java -jar target/sysmon.jar --log metrics.csv     # also append one CSV row per sample
```

Here is `--once` on a GitHub Actions Linux runner, copied from the CI log:

```
$ java -jar target/sysmon.jar --once --no-color --top 5 -a "mem > 1%"
 sysmon  ·  GNU/Linux Ubuntu 26.04.1 LTS (Resolute Raccoon) build 7.0.0-1024-azure  ·  up 0h 01m  ·…

 CPU  ████▊·············································   9.6%
        0 ▋···  14%   1 ▍···   9%   2 ▍···   8%   3 ▎···   7%
 MEM  ████▌·············································   9.1%  1.42 GiB / 15.6 GiB
 SWAP ··················································   0.0%  0 B / 3.00 GiB
 NET  ↓ 2.49 KiB/s      ↑ 15.2 KiB/s

 DISKS
   /                    ████████████████▎·······················  40.6%  58.6 GiB / 144 GiB
   /boot                ██████··································  14.9%  147 MiB / 988 MiB
   /boot/efi            ██▍·····································   6.0%  6.26 MiB / 104 MiB

 PROCESSES (166)
       PID  NAME                                                                    CPU       MEM
      2844  java                                                                   4.6%  76.2 MiB
      2464  Runner.Worker                                                          2.2%   152 MiB
      2384  provjobd3809562                                                        0.7%   129 MiB
      2353  hosted-compute-                                                        0.0%   412 MiB
      2449  Runner.Listener                                                        0.0%  96.1 MiB

 ALERTS
   ● FIRING   mem > 1%
```

The live view redraws in place on the terminal's alternate screen. It adds sparklines for CPU
and network and colours bars by level (cyan, then yellow at 70%, red at 90%); the percentage is
always printed too. Firing and resolved alerts get a log line and ring the terminal bell. The
layout adapts to the terminal size: the process list shrinks to fit, and no line is ever wider
than the window.

## Alert rules

```
rule     := metric op number [unit] ["for" duration]
metric   := cpu | core | mem | swap | disk | disk:MOUNT | net.rx | net.tx | load
op       := >  >=  <  <=
unit     := %  for cpu/core/mem/swap/disk,  B/s KiB/s MiB/s GiB/s KB/s MB/s GB/s  for network
duration := 500ms | 30s | 2m | 1h
```

- `core` is the busiest single core, and `disk` the fullest disk.
- A rule with a duration fires only after the condition has held without a break for that long,
  so a one-second spike doesn't trip `cpu > 90% for 30s`. It resolves as soon as the condition
  stops holding. Each change is reported once.
- Bad rules get specific errors, for example `cpu is a percentage: write e.g. 90%` or
  `unknown metric "gpu"`.

## How it works

```
OshiSource ──RawSample──► Sampler ──Snapshot──► AlertEngine
 (counters)               (deltas → rates)  └──► Dashboard ──lines──► Terminal
```

**Counters in, rates out.** CPU ticks, network bytes and process CPU time are cumulative
counters, so one reading says nothing about "now".
[Sampler](src/main/java/io/github/richardmagiday/sysmon/metrics/Sampler.java) compares two
readings:
- **CPU:** busy ticks / total ticks per core. A counter that goes backwards (a reset) counts as
  an idle interval, never a negative one.
- **Processes:** CPU time used divided by wall time × cores, giving each process's share of the
  whole machine. Processes are matched by PID *and* start time, because operating systems reuse
  PIDs.

Everything after `OshiSource` is pure code, so it's tested with fake readings.

**Rendering is a pure function.**
[Dashboard](src/main/java/io/github/richardmagiday/sysmon/render/Dashboard.java) turns a
snapshot and its history into lines of text. The tests render it at 40×20 through 200×60, with
and without colour, strip the ANSI codes, and check that every line fits.
[Terminal](src/main/java/io/github/richardmagiday/sysmon/terminal/Terminal.java) handles output:
- It enables ANSI escape processing on classic Windows consoles through JNA (`SetConsoleMode`),
  and reads the window size from the console API or `stty`.
- It redraws by overwriting lines in place rather than clearing the screen, which avoids flicker.
- It restores the screen and cursor on Ctrl+C.

**A Windows quirk handled.** OSHI reads Windows process data from the system's performance
counters. On a machine where that counter set is damaged, OSHI throws "Missing performance
counter value" (`lodctr /R` as administrator usually repairs this). When that happens, the
monitor falls back to the JDK's `ProcessHandle` API. That gives CPU times but not memory, so the
MEM column shows "—" instead of crashing. I hit this on my own machine.

## Tests

```bash
./mvnw test
```

54 tests:
- byte formatting, eighth-block bars and sparklines;
- the sampler's delta maths;
- rule parsing and the alert state machine;
- dashboard layout at many terminal sizes;
- the command line, JSON and CSV output, using a fake machine;
- one test that reads the real machine through OSHI.

CI runs on Linux, Windows and macOS, then runs the packaged jar on the runner and validates its
JSON.

## License

MIT
