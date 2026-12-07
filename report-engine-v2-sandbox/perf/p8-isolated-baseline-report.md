# Report Engine V2 — P8 Isolated Performance Baseline Report

- **Date:** 2026-12-07
- **Branch:** `feat/report-engine-v2-p8-perf` (branched from `feat/report-engine-v2-p0-sandbox`)
- **Spec Reference:** `docs/superpowers/specs/2026-12-06-report-engine-v2/08-verification-release-ar.md` & `10-open-decisions-ar.md` (`O10`)
- **Protocol:** `5 warmup + 20 timed runs` per benchmark case; nearest-rank `p50` (10th of 20) and `p95` (19th of 20), plus `max` (20th of 20).
- **Synthetic Scales:** `1`, `3`, `44`, `121`, and `200` synthetic students with deterministic Arabic names, `12` held monthly sessions (`2026-11-01` to `2026-11-26`), `matrixCells` (`12 × students`), and `recitationLog` entries (~`14.5` recitations/student/month, matching the R2 `08` reference cardinality of `640` recitations at `44` students).
  - **Quran Coordinate Validity:** Every synthetic recitation range uses strictly valid Hafs/Madinah surah/ayah coordinates (`1 <= start.ayah <= end.ayah <= maxAyah`) verified programmatically against `QuranMetadata.kt` (`ayahCounts`) across Surahs `2` (`1..286`), `18` (`1..110`), `36` (`1..83`), `67` (`1..30`), `78` (`1..40`), `79` (`1..46`), `80` (`1..42`), `87` (`1..19`), `89` (`1..30`), `96` (`1..19`), `112` (`1..4`), `113` (`1..5`), and `114` (`1..6`). Note: `pages` fields are synthetic canonical decimals (this isolated contract suite does not invoke a P2 Mushaf page-range oracle).
  - **Single-Student Family Scoping:** In the all-19-family sweep, `guardian` and `individual` use authorized single-student fixtures (`1` row, no cohort `student_count` metric, no `rank` on `guardian`). Zero production or personal data is used.

> **Deferred Scope Disclaimer (R2 `O10` — No Production Merge / G5–G6 Gated):** This report measures **isolated pure-contract performance** in desktop Node.js and Kotlin JVM only (semantic validation, RFC 8785 JCS canonicalization + SHA-256, `canonicalRequestKey` throughput, and all-19-family contract validation sweeps). **The following benchmarks are NOT measured here and remain deferred until cross-track integration (`O10`):**
> - Actual **XLSX / DOCX / PDF export timing**, 121- and 200-row OOXML serialization, and export package size
> - **Low-memory Android device** (`minSdk 23` representative weak device & Android 16) cold/warm runs, Android ART GC pauses, and **PSS/RSS** memory profiling
> - **Throttled network** (`300 KB/s`, `200 ms RTT`) fresh snapshot assembly & cancellation (`<= 500 ms` UI response)
> - P2 domain analytics computation, SQLite/Room I/O, WebView HTML-to-PDF rendering, `PdfRenderer` rasterization, main-thread stall telemetry, 10k-row bounded reject integration tests, and APK size delta
>
> Proposed budgets in `08-verification-release-ar.md` (including `<= 1,000 ms` cached analytics and `<= 64 MiB` Android memory) remain **proposed (not approved / not demonstrated)** until full integration and device evidence is collected under `O10`.

## 1. Execution Environment & Memory Methodology

| Component | Measured Environment |
|---|---|
| Host OS / Arch | Linux x86_64 (`amd64`) |
| CPU | Intel(R) Xeon(R) 6985P-C (2 vCPUs) |
| RAM | 7.8 GiB |
| Node.js Runtime | `v18.20.4` (reproducible workflow on Node 20 / Kotlin 2.2.21 / JDK 17 tracked for CI integration) |
| Kotlin / JVM Runtime | `kotlinc-jvm 2.0.21` on `OpenJDK 64-Bit Server VM 17.0.21` (`-Xmx512m`), `JUnit 4.13.2` |

### Honest Memory Peak Methodology
- **Kotlin JVM (`ReportPerformanceV2BenchmarkTest.kt`):** Uses `ManagementFactory.getMemoryPoolMXBeans()` filtered to `MemoryType.HEAP`. Before each benchmark's 20 timed runs (after warmup), `pool.resetPeakUsage()` is called on every heap pool; after the timed runs, `peakHeapPools` sums `pool.peakUsage.used` across all heap pools (alongside `heapBefore` and `heapAfter` from `ManagementFactory.getMemoryMXBean()`). This avoids post-operation GC hiding peak allocation.
- **Node.js (`run-p8-benchmarks.mjs`):** Explicitly samples `process.memoryUsage()` (`rss` and `heapUsed`) before and after every timed iteration, reporting absolute `peakRss` and `peakHeapUsed` high-water marks in MiB (machine-readable raw timings and full 64-char digests are emitted via `--json`). Note that V8 GC can still reclaim short-lived objects mid-iteration.
- **Desktop JVM/V8 vs. Android ART `<= 64 MiB` Budget:** Desktop OpenJDK 17 (`-Xmx512m`) G1GC/Eden ergonomics and desktop Node.js V8 RSS/heapUsed are **not equivalent** to Android ART PSS/RSS on a memory-constrained device. The `<= 64 MiB` Android budget is **not demonstrated** here. On desktop OpenJDK 17, `peakHeapPools` exceeded `64 MiB` on `validateSnapshot` at all 5 scales (`75.234 MiB` to `339.926 MiB`), on `hashSnapshot` at `44`, `121`, and `200` students (`179.181 MiB`, `214.875 MiB`, `314.737 MiB`), and on `canonicalRequestKey` (`229.943 MiB`). In Node.js, `peakHeapUsed` exceeded `64 MiB` on `validateSnapshot` at `121` and `200` students (`74.974 MiB`, `79.468 MiB`), on `hashSnapshot` at `1`, `121`, and `200` students (`64.222 MiB`, `75.174 MiB`, `75.393 MiB`), and on the 19-family sweep at `121` and `200` students (`72.701 MiB`, `97.158 MiB`). This reflects (a) desktop GC deferring collection when `-Xmx512m` headroom is abundant and (b) intermediate `StringBuilder` / `joinToString` string allocations in `canonicalizeJcs` across 20 consecutive runs. Streaming `canonicalizeJcs` directly into `MessageDigest.update` and profiling real PSS/RSS under Android ART are deferred to `O10`.

## 2. Full 64-Character Cross-Runtime SHA-256 Parity (`recitation_matrix`)

Both `run-p8-benchmarks.mjs` (Node.js) and `ReportPerformanceV2BenchmarkTest.kt` (Kotlin JVM) pin and automatically assert **full 64-character lowercase hex SHA-256 digests** across all 5 synthetic scales on identical deterministic fixtures:

| Students | Recitations | Matrix Cells | Full 64-Char SHA-256 Digest (Node.js == Kotlin JVM) | Parity |
|---:|---:|---:|---|---|
| 1 | 13 | 12 | `ae4f974ff993c5f4f11b198d21ebef176b6f9b9cf8aefba7dcd6f204c080033e` | EXACT MATCH (64/64) |
| 3 | 42 | 36 | `9ead8c87f86cd7a1906548885f299cf8ed68db0c86f0124bc56650665bb1a9ed` | EXACT MATCH (64/64) |
| 44 | 640 | 528 | `ec71051675ce449e512321c1e2cf8b3e72ac3e3869b6baf60f98aafd6719e449` | EXACT MATCH (64/64) |
| 121 | 1,760 | 1,452 | `e1de474c5861fabc0056539e1f69d98d825c8d87f3fa534b87eb3601f17eaf9f` | EXACT MATCH (64/64) |
| 200 | 2,908 | 2,400 | `4ed9f510d6b70be5bb978ff717204e4cd519126ac1d775b925c3d9023489e03c` | EXACT MATCH (64/64) |

## 3. Measured Node.js Results (`run-p8-benchmarks.mjs`)

Command executed:
```bash
node report-engine-v2-sandbox/perf/run-p8-benchmarks.mjs --json /tmp/p8-node-results.json
```

### Benchmark 1: `ReportSnapshot` Semantic Validation (`validateSnapshot`, `recitation_matrix`)
*(Pure-contract validation including structural/referential checks and internal `hashSnapshot` verification; excludes P2 domain computations, DB/network I/O, layout, and export.)*

| Students | Sessions | Matrix Cells | Recitations | JSON Size (KiB) | p50 (ms) | p95 (ms) | max (ms) | Peak RSS (MiB) | Peak HeapUsed (MiB) |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | 12 | 12 | 13 | 10.631 | 0.457 | 0.543 | 1.681 | 136.762 | 61.024 |
| 3 | 12 | 36 | 42 | 26.548 | 1.117 | 1.683 | 1.809 | 128.199 | 52.114 |
| 44 | 12 | 528 | 640 | 353.925 | 15.470 | 16.918 | 17.699 | 132.398 | 55.186 |
| 121 | 12 | 1,452 | 1,760 | 967.741 | 39.958 | 47.871 | 50.154 | 159.340 | 74.974 |
| 200 | 12 | 2,400 | 2,908 | 1,597.124 | 72.234 | 97.419 | 111.583 | 157.605 | 79.468 |

### Benchmark 2: RFC 8785 JCS Canonicalization + SHA-256 (`hashSnapshot`, `recitation_matrix`)

| Students | Recitations | JSON Size (KiB) | p50 (ms) | p95 (ms) | max (ms) | Peak RSS (MiB) | Peak HeapUsed (MiB) |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | 13 | 10.631 | 0.346 | 0.414 | 1.151 | 141.016 | 64.222 |
| 3 | 42 | 26.548 | 0.856 | 1.225 | 1.533 | 135.426 | 58.510 |
| 44 | 640 | 353.925 | 14.238 | 16.912 | 16.940 | 139.234 | 61.195 |
| 121 | 1,760 | 967.741 | 47.059 | 57.192 | 57.440 | 159.953 | 75.174 |
| 200 | 2,908 | 1,597.124 | 73.811 | 88.288 | 95.418 | 157.887 | 75.393 |

### Benchmark 3: `canonicalRequestKey` Throughput (1,000 ops/run across 19 Arabic-filter templates)

| Ops / Run | p50 (ms) | p95 (ms) | max (ms) | p50 Throughput (ops/s) | p95 Throughput (ops/s) | p50 (µs/op) | Peak RSS (MiB) | Peak HeapUsed (MiB) |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1,000 | 13.933 | 17.088 | 18.651 | 71,772 | 58,521 | 13.933 | 134.297 | 57.156 |

### Benchmark 4: All-19-Family Contract Validation Sweep (`validateSnapshot`, includes internal `hashSnapshot`)
*(Runs `validateSnapshot` once per family — no redundant double-hash. `guardian` and `individual` use single-student authorized fixtures without cohort metrics.)*

| Students | Families | Total JSON Size (KiB) | p50 (ms) | p95 (ms) | max (ms) | Peak RSS (MiB) | Peak HeapUsed (MiB) |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | 19 | 93.286 | 2.987 | 3.614 | 3.627 | 139.547 | 56.841 |
| 3 | 19 | 158.596 | 5.401 | 5.759 | 5.869 | 140.797 | 57.565 |
| 44 | 19 | 1,497.965 | 60.412 | 67.171 | 73.363 | 146.609 | 61.337 |
| 121 | 19 | 4,011.777 | 177.687 | 193.851 | 198.626 | 171.008 | 72.701 |
| 200 | 19 | 6,592.043 | 297.201 | 332.085 | 356.613 | 187.809 | 97.158 |

## 4. Measured Kotlin JVM Results (`ReportPerformanceV2BenchmarkTest.kt`)

Executed with `kotlinc-jvm 2.0.21` + `OpenJDK 17.0.21` (`-Xmx512m`) + `JUnit 4.13.2` alongside `ReportContractV2Test` (automatic Node.js golden-vector fallback verified from `source/app` with no pre-generated fixture on disk: `OK (11 tests)`, total JUnit wall time `4.77 s`).

### Kotlin `ReportCanonicalHasherV2.hashSnapshot` (`recitation_matrix`)

| Students | Recitations | Matrix Cells | p50 (ms) | p95 (ms) | max (ms) | Heap Before (MiB) | Heap After (MiB) | Peak Heap Pools (MiB) | CI Ceiling (ms) |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | 13 | 12 | 1.143 | 2.445 | 2.897 | 47.689 | 60.689 | 60.689 | 250 |
| 3 | 42 | 36 | 1.534 | 3.065 | 3.140 | 15.145 | 49.145 | 49.145 | 350 |
| 44 | 640 | 528 | 8.454 | 14.015 | 14.334 | 85.797 | 178.926 | 179.181 | 1,000 |
| 121 | 1,760 | 1,452 | 18.581 | 26.121 | 33.905 | 88.742 | 80.507 | 214.875 | 2,000 |
| 200 | 2,908 | 2,400 | 39.644 | 56.232 | 59.277 | 184.237 | 186.742 | 314.737 | 3,000 |

### Kotlin `ReportSemanticValidatorV2.validateSnapshot` (`recitation_matrix`)

| Students | Recitations | Matrix Cells | p50 (ms) | p95 (ms) | max (ms) | Heap Before (MiB) | Heap After (MiB) | Peak Heap Pools (MiB) | CI Ceiling (ms) |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | 13 | 12 | 1.469 | 3.337 | 6.634 | 64.689 | 4.145 | 76.689 | 350 |
| 3 | 42 | 36 | 1.371 | 2.232 | 5.186 | 58.145 | 20.234 | 75.234 | 500 |
| 44 | 640 | 528 | 7.253 | 17.545 | 19.277 | 146.926 | 23.133 | 181.535 | 1,500 |
| 121 | 1,760 | 1,452 | 19.123 | 29.571 | 30.224 | 182.507 | 168.712 | 271.512 | 3,000 |
| 200 | 2,908 | 2,400 | 45.844 | 59.710 | 62.266 | 261.744 | 142.928 | 339.926 | 4,000 |

### Kotlin `ReportCanonicalHasherV2.canonicalRequestKey` Throughput (1,000 ops/run)

| Ops / Run | p50 (ms) | p95 (ms) | max (ms) | p50 Throughput (ops/s) | p95 Throughput (ops/s) | Peak Heap Pools (MiB) | CI Ceiling (ms) |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 1,000 | 14.216 | 15.488 | 15.813 | 70,341 | 64,567 | 229.943 | 1,000 |

## 5. Engineering Observations & Scope Boundaries

1. **Full 64-Character Bit-for-Bit Parity Verified:** Across all 5 scales (`1`, `3`, `44`, `121`, `200` students; up to `2,908` recitations and `2,400` matrix cells) with 100% `QuranMetadata`-valid surah/ayah ranges, Node.js and Kotlin JVM produced identical full 64-character SHA-256 digests, now pinned and asserted automatically in both suites.
2. **Contract-Layer Scaling (Not Equivalent to End-to-End Analytics Budget):** Pure-contract `validateSnapshot` `p95` scales roughly linearly (`16.918 ms` Node / `17.545 ms` Kotlin at `44` students; `97.419 ms` Node / `59.710 ms` Kotlin at `200` students). This measures **only** canonical hashing + structural/referential validation and must **not** be treated as equivalent to the full end-to-end cached analytics budget (`<= 1,000 ms`), which also includes P2 domain computation, storage/network I/O, layout, and rendering.
3. **Memory Optimization Candidate for `O10`:** Because `peakHeapPools` on desktop OpenJDK 17 (`-Xmx512m`) reached `179.181 MiB` (`44` students) to `339.926 MiB` (`200` students) across 20 back-to-back runs, streaming `canonicalizeJcs` directly into `MessageDigest.update` (eliminating intermediate full-document `String` / `StringBuilder` copies) is a concrete optimization candidate to evaluate alongside Android ART PSS/RSS profiling during `O10` integration.
4. **CI Reliability Fix (`ReportContractV2Test.kt`):** `locateGoldenVectorsFile()` now falls back to invoking `node report-engine-v2-sandbox/node/verify-p0.mjs <tmpFile>` via `ProcessBuilder` (cached once per JVM run) when `p0-golden-vectors.json` is not pre-generated on disk, closing the Android Gradle CI failure (`ReportContractV2Test.kt:23`).
