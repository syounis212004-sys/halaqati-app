# Report Engine V2 — P8 Isolated Performance Baseline Report

- **Date:** 2026-12-07
- **Branch:** `feat/report-engine-v2-p8-perf` (branched from `feat/report-engine-v2-p0-sandbox`)
- **Spec Reference:** `docs/superpowers/specs/2026-12-06-report-engine-v2/08-verification-release-ar.md` & `10-open-decisions-ar.md` (`O10`)
- **Protocol:** `5 warmup + 20 timed runs` per benchmark case; nearest-rank `p50` (10th of 20) and `p95` (19th of 20), plus `max` (20th of 20) and memory delta (`RSS` / `heapUsed` in Node.js; `totalMemory - freeMemory` in JVM).
- **Synthetic Scales:** `1`, `3`, `44`, `121`, and `200` synthetic students with deterministic realistic Arabic names, `12` held monthly sessions (`2026-11-01` to `2026-11-26`), `matrixCells` (`12 × students`), and `recitationLog` entries (~`14.5` recitations/student/month, matching the R2 `08` reference cardinality of ~600 recitations at 44 students). Zero production or personal data is used.

> **Deferred Scope Notice (R2 `O10`):** This report measures **isolated pure-contract performance** in Node.js and Kotlin JVM (semantic validation, RFC 8785 JCS canonicalization + SHA-256, `canonicalRequestKey` throughput, and all-19-family sweeps). **Android physical/emulator low-memory device benchmarks (minSdk 23 & Android 16), throttled network (`300 KB/s`, `200 ms RTT`), WebView HTML-to-PDF rendering, `PdfRenderer` rasterization, main-thread stall telemetry, and APK size delta are explicitly deferred until integration per R2 `O10`.** Proposed budgets in `08-verification-release-ar.md` remain *proposed (not approved)* until full device integration evidence is collected.

---

## 1. Execution Environment

| Component | Measured Environment |
|---|---|
| Host OS / Arch | Linux x86_64 (`amd64`) |
| CPU | Intel(R) Xeon(R) 6985P-C (2 vCPUs) |
| RAM | 7.8 GiB |
| Node.js Runtime | `v18.20.4` |
| Kotlin / JVM Runtime | `kotlinc-jvm 2.0.21` on `OpenJDK 64-Bit Server VM 17.0.21` (`-Xmx512m`), `JUnit 4.13.2` |

---

## 2. Measured Node.js Results (`run-p8-benchmarks.mjs`)

Command executed:
```bash
node report-engine-v2-sandbox/perf/run-p8-benchmarks.mjs --json /tmp/p8-node-results.json
```

### Benchmark 1: `ReportSnapshot` Semantic Validation (`validateSnapshot`, `recitation_matrix`)
*(Includes full structural/referential checks across rows, sessions, `matrixCells`, `recitationLog`, metric decimals, and internal `hashSnapshot` verification.)*

| Students | Sessions | Matrix Cells | Recitations | JSON Size (KiB) | p50 (ms) | p95 (ms) | max (ms) | RSS Δ (MiB) | Peak Heap Δ (MiB) |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | 12 | 12 | 13 | 10.646 | 0.369 | 0.482 | 1.390 | -8.672 | 0.000 |
| 3 | 12 | 36 | 42 | 26.581 | 1.016 | 1.387 | 1.548 | 0.000 | 13.926 |
| 44 | 12 | 528 | 640 | 353.586 | 14.714 | 15.496 | 16.132 | 0.727 | 12.623 |
| 121 | 12 | 1,452 | 1,760 | 966.559 | 41.575 | 55.674 | 56.669 | -9.887 | 23.512 |
| 200 | 12 | 2,400 | 2,908 | 1,595.015 | 70.227 | 81.742 | 82.608 | 2.059 | 14.386 |

### Benchmark 2: RFC 8785 JCS Canonicalization + SHA-256 (`hashSnapshot`, `recitation_matrix`)

| Students | Recitations | JSON Size (KiB) | SHA-256 Prefix | p50 (ms) | p95 (ms) | max (ms) | RSS Δ (MiB) | Peak Heap Δ (MiB) |
|---:|---:|---:|---|---:|---:|---:|---:|---:|
| 1 | 13 | 10.646 | `7290aecc6488` | 0.336 | 0.390 | 0.396 | 0.000 | 9.832 |
| 3 | 42 | 26.581 | `fa3712d37bc5` | 0.888 | 1.278 | 1.315 | 0.000 | 13.097 |
| 44 | 640 | 353.586 | `9fc5f57713c9` | 13.885 | 14.820 | 14.925 | 1.316 | 0.833 |
| 121 | 1,760 | 966.559 | `0f24f7d79ecf` | 40.086 | 49.851 | 50.829 | 6.281 | 27.720 |
| 200 | 2,908 | 1,595.015 | `5a09a69ae925` | 67.025 | 81.893 | 83.315 | 29.230 | 37.031 |

### Benchmark 3: `canonicalRequestKey` Throughput (1,000 ops/run across 19 Arabic-filter templates)

| Ops / Run | p50 (ms) | p95 (ms) | max (ms) | p50 Throughput (ops/s) | p95 Throughput (ops/s) | p50 (µs/op) | RSS Δ (MiB) | Peak Heap Δ (MiB) |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1,000 | 13.568 | 14.396 | 14.599 | 73,703 | 69,464 | 13.568 | 0.000 | 9.822 |

### Benchmark 4: All-19-Family Full Contract Validation + Hashing Sweep (`REPORT_TYPES`)

| Students | Families | Total JSON Size (KiB) | p50 (ms) | p95 (ms) | max (ms) | RSS Δ (MiB) | Peak Heap Δ (MiB) |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | 19 | 93.481 | 5.782 | 6.468 | 6.617 | 5.500 | 8.624 |
| 3 | 19 | 187.115 | 12.267 | 12.927 | 13.991 | 0.125 | 4.786 |
| 44 | 19 | 2,105.481 | 166.970 | 170.833 | 171.362 | 3.785 | 10.794 |
| 121 | 19 | 5,703.923 | 481.534 | 535.836 | 537.166 | 3.219 | 27.540 |
| 200 | 19 | 9,395.882 | 866.897 | 927.964 | 937.804 | 6.480 | 70.406 |

---

## 3. Measured Kotlin JVM Results (`ReportPerformanceV2BenchmarkTest.kt`)

Executed with `kotlinc-jvm 2.0.21` + `OpenJDK 17.0.21` + `JUnit 4.13.2` (`OK (2 tests)`, total JUnit wall time `4.352 s`):

### Kotlin `ReportCanonicalHasherV2.hashSnapshot` (`recitation_matrix`)

| Students | Recitations | Matrix Cells | SHA-256 Prefix (Matches Node) | p50 (ms) | p95 (ms) | max (ms) | Heap Δ (MiB) | Peak Heap Δ (MiB) | CI Ceiling (ms) |
|---:|---:|---:|---|---:|---:|---:|---:|---:|---:|
| 1 | 13 | 12 | `7290aecc6488` | 0.997 | 3.179 | 3.794 | 4.429 | 4.429 | 250 |
| 3 | 42 | 36 | `fa3712d37bc5` | 1.226 | 4.142 | 5.282 | -12.817 | 8.270 | 350 |
| 44 | 640 | 528 | `9fc5f57713c9` | 12.844 | 18.892 | 19.066 | 56.083 | 98.300 | 1,000 |
| 121 | 1,760 | 1,452 | `0f24f7d79ecf` | 20.981 | 28.235 | 37.986 | 60.531 | 70.532 | 2,000 |
| 200 | 2,908 | 2,400 | `5a09a69ae925` | 35.577 | 41.055 | 51.824 | -145.466 | 0.000 | 3,000 |

### Kotlin `ReportSemanticValidatorV2.validateSnapshot` (`recitation_matrix`)

| Students | Recitations | Matrix Cells | p50 (ms) | p95 (ms) | max (ms) | Heap Δ (MiB) | Peak Heap Δ (MiB) | CI Ceiling (ms) |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | 13 | 12 | 1.397 | 2.626 | 5.021 | 13.000 | 13.000 | 350 |
| 3 | 42 | 36 | 2.118 | 2.559 | 5.139 | 35.823 | 35.823 | 500 |
| 44 | 640 | 528 | 9.982 | 15.945 | 21.704 | -76.663 | 70.061 | 1,500 |
| 121 | 1,760 | 1,452 | 20.880 | 25.773 | 26.587 | -30.094 | 70.181 | 3,000 |
| 200 | 2,908 | 2,400 | 31.254 | 36.661 | 43.392 | 49.995 | 49.995 | 4,000 |

### Kotlin `ReportCanonicalHasherV2.canonicalRequestKey` Throughput (1,000 ops/run)

| Ops / Run | p50 (ms) | p95 (ms) | max (ms) | p50 Throughput (ops/s) | p95 Throughput (ops/s) | Peak Heap Δ (MiB) | CI Ceiling (ms) |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 1,000 | 12.108 | 13.920 | 15.108 | 82,590 | 71,840 | 78.002 | 1,000 |

---

## 4. Engineering Observations & Cross-Runtime Comparison

1. **Bit-for-Bit Parity at Scale (1–200 Students):** Across all five scales (`1`, `3`, `44`, `121`, `200` students; up to `2,908` recitations and `2,400` matrix cells), Node.js and Kotlin JVM produced **identical SHA-256 digests** (`7290aecc6488`, `fa3712d37bc5`, `9fc5f57713c9`, `0f24f7d79ecf`, `5a09a69ae925`).
2. **Linear Scaling & Headroom Against R2 Proposed Budgets:**
   - At the R2 reference scale (`44` students / `640` recitations / `~354 KiB` JSON), `validateSnapshot` `p95` is **`15.496 ms`** in Node.js and **`15.945 ms`** in Kotlin JVM — `< 2%` of the proposed `<= 1,000 ms` cached analytics budget in `08-verification-release-ar.md`.
   - At `200` students (`2,908` recitations / `~1.56 MiB` JSON), `validateSnapshot` `p95` is **`81.742 ms`** in Node.js and **`36.661 ms`** in Kotlin JVM (HotSpot C2 JIT overtakes V8 by ~2.2× once warmed at larger scales).
3. **Dominant Cost Breakdown:** In Node.js at `44` students, `hashSnapshot` accounts for `13.885 ms` out of `14.714 ms` total `validateSnapshot` `p50` (~`94%` of validation time is RFC 8785 JCS projection + sorting + string serialization, while pure semantic/referential validation adds `< 1 ms`).
4. **Memory Behavior:** Negative deltas in both V8 and HotSpot reflect GC sweeps occurring during the 20 timed runs. Peak transient heap allocation during 20 consecutive `hashSnapshot` calls at 200 students reached `37.031 MiB` in Node.js and up to `98.300 MiB` in Kotlin JVM (due to `StringBuilder` + `joinToString` intermediate string allocations in `canonicalizeJcs`); on low-memory Android devices (`O10`), streaming `canonicalizeJcs` directly into a `DigestOutputStream` / `MessageDigest.update` buffer is a straightforward optimization candidate if needed during integration.

---

## 5. Deferred Benchmarks (R2 `O10`)

The following benchmarks are **not measured** in this isolated P8 sandbox and remain required before G5/G6 release approval:
- Low-memory Android device (`minSdk 23` representative weak device + Android 16) cold/warm runs
- Throttled network (`300 KB/s`, `200 ms RTT`) fresh snapshot assembly & cancellation (`<= 500 ms` UI response)
- WebView HTML-to-PDF rendering & `PdfRenderer` PNG rasterization (`1 / 3 / 44 / 121+` rows)
- Main-thread stall telemetry, GC pause profiling under Android ART, and APK size delta
