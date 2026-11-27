# Partner frame benchmark

Opt-in Android instrumentation workload on a local preview account: 60 saved
positions, 62 publications, 12 generated local JPEGs (960×720). No live venue,
publication, payment, or photo upload is involved. Network latency is excluded.

Start an Android device/emulator, then run:

```sh
./gradlew :partnerAndroidApp:connectedBenchmarkAndroidTest \
  -PpartnerFrameBenchmark=true \
  -Pandroid.testInstrumentationRunnerArguments.class=com.sarqyt.partner.android.PartnerFrameBenchmark \
  -Pandroid.testInstrumentationRunnerArguments.frameBenchmark=true
adb pull /sdcard/Download/sarqyt-partner-frames /tmp/partner-frames
python3 tools/partner-frame-benchmark/summarize.py /tmp/partner-frames
```

The benchmark build uses release Compose/compiler settings and `debuggable=false`,
but disables R8 and resource shrinking so in-process instrumentation can inject
the preview account. It is not identical to the store build. It has a separate
application ID and debug signing. Regular debug tests skip the opt-in workload.

The workload warms the catalogue, then collects three runs of 20 swipes for the
catalogue and history, 24 tab switches, and eight dialog open/close cycles. System
`gfxinfo` counters are reset for each scenario. Raw dumps include global and
per-window summaries; the parser intentionally reads only the first/global one.

Report jank counts and total-frame timing percentiles, not `1000 / frame time` as
FPS. Workload pauses and static screens make `frames / test duration` misleading.
`DisplayPresentTime` can be zero on emulators, so exact displayed FPS is unavailable.
GPU-only histogram overflow buckets and legacy jank counters should not be confused
with the current system jank metric. Preserve raw dumps to inspect these differences.

These are diagnostic measurements, not hardware-independent pass/fail thresholds.
A release build on physical target phones is needed to validate sustained 60 FPS.
Android documentation: https://developer.android.com/tools/dumpsys#gfxinfo

To repeat only tab/dialog measurements, add `-Pandroid.testInstrumentationRunnerArguments.framePhase=interactions`. Dialog actions use accessibility ACTION_CLICK; swipes use injected touch events.
