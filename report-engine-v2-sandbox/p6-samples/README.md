# Report Engine V2 — P6 Export Engine Samples & Verification

This directory documents how to run the isolated P6 pure Kotlin JVM Export Engine JUnit 4 tests and inspect/verify generated `.xlsx`, `.docx`, `.csv`, `.txt`, `.html`, and batch `.zip` artifacts across all **19 report families** plus the **121-row stress test**.

## Implemented P6 Exporters (Zero External Dependencies, Android API 23+)

All writers live under `source/app/src/main/java/com/mohammedsamir/halaqati/documents/reports/v2/export/` and use only standard Kotlin + Android API 23 compatible JDK APIs (`java.util.zip.ZipOutputStream`, `java.io.File`, `java.security.MessageDigest`):

- `ExportContractV2.kt` — `ExportFormatV2` (`XLSX`, `DOCX`, `CSV`, `TEXT`, `HTML_PRINT_BUNDLE`, `BATCH_ZIP`), DocumentModel v0.1 aligned `ExportCellV2` (`TextCell`, `NumericCell` with P0 `ReportDecimalRulesV2.canonicalDecimalRegex` + IEEE-754 underflow/fidelity checks, `PercentageCell`, `DateCell`, `DateTimeCell`, `RangeCell`, `MissingCell`, `BooleanCell`), keyed/positional `ExportRowV2`, `summaryRows`, `additionalSections`, `ExportProvenanceV2` (`cached` -> draft watermark per `O8`, `watermarkText`, `displayTimezone`, `redactedFieldCodes`), dynamic `ExportCoverageManifestV2.includesAllRows`, safe filename builder, `ExportCancellationToken`, UTF-16 surrogate-pair-preserving `escapeXml`, and API 23 `ExportFileWriterV2` with immutable target guard (`allowOverwrite = false`).
- `XlsxStreamingWriterV2.kt` — Pure streaming OOXML `.xlsx` (`rightToLeft="1"`, frozen top header row, `<autoFilter>`, numeric `<c t="n">` with IEEE-754 >15-digit & underflow-to-zero lossless text fallback tracking, summary rows, and `sheet2.xml` Metadata).
- `DocxStreamingWriterV2.kt` — Pure streaming OOXML WordprocessingML `.docx` (`Cairo` font mapping, `<w:bidi/>`, `<w:rtl/>`, `<w:bidiVisual/>`, repeating `<w:tblHeader/>`, summary rows, additional sections, blank decorative signature lines per `O21`, strict XML escaping — zero HTML masquerade).
- `CsvAndTextWriterV2.kt` — RFC 4180 UTF-8 CSV (optional BOM + strict formula neutralization for string cells starting with `=`, `+`, `-`, `@`, `\t`, `\r` while leaving typed numeric values untouched) + Arabic summary text exporter with provenance/as-of/warning/redaction header.
- `HtmlPrintBundleAdapterV2.kt` — Offline Arabic RTL HTML print bundle (`HTML_PRINT_BUNDLE`) with local `Cairo` font ref, strict HTML escaping (XSS-safe), zero external URLs or scripts, draft watermark overlay, and `O21` blank decorative signature block.
- `BatchExporterV2.kt` — All-or-explicit-failure deterministic ZIP archive containing all generated artifacts plus `manifest.json` with artifact count, row coverage, and per-file SHA-256 `artifactHash`.

## 1. Run the Isolated P6 JUnit 4 Test Suite

From the `source/` directory:

```bash
gradle --no-daemon :app:testDebugUnitTest \
  --tests "com.mohammedsamir.halaqati.documents.reports.v2.export.ReportExportersV2Test"
```

## 2. Generate & Inspect All 19-Family Sample Files

Pass `-Dhalaqati.p6.samples.outDir` to materialize all 101 sample files (19 families × 5 formats = 95 files, 5 stress-test 121-row files, and 1 deterministic batch `.zip`), then run the lightweight Python verifier:

```bash
mkdir -p out/p6-samples

(cd source && gradle --no-daemon :app:testDebugUnitTest \
  --tests "com.mohammedsamir.halaqati.documents.reports.v2.export.ReportExportersV2Test" \
  -Dhalaqati.p6.samples.outDir="$(cd .. && pwd)/out/p6-samples")

python3 report-engine-v2-sandbox/p6-samples/verify-p6-samples.py out/p6-samples
```

The verified sample manifest from our local `kotlinc` + JUnit 4 + `verify-p6-samples.py` run is recorded in `p6-19-family-sample-manifest.json`.
