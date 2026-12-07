# Report Engine V2 — P6 Export Engine Samples & Verification

This directory documents how to run the isolated P6 pure Kotlin JVM Export Engine JUnit 4 tests and inspect/verify generated `.xlsx`, `.docx`, `.csv`, and `.txt` artifacts across all **19 report families**.

## Implemented P6 Exporters (Zero External Dependencies)

All writers live under `source/app/src/main/java/com/mohammedsamir/halaqati/documents/reports/v2/export/` and use only standard Kotlin + JDK (`java.util.zip.ZipOutputStream`, `java.nio.file`, `java.security.MessageDigest`):

- `ExportContractV2.kt` — `ExportFormatV2`, typed `ExportCellV2` (`TextCell`, `NumericCell`, `MissingCell`, `BooleanCell`), `ExportTableV2`, `ExportProvenanceV2`, `ExportCoverageManifestV2`, `ExportArtifactResultV2`, safe filename builder (`type_scopeAlias_from_to_engineVersion_revision.ext`), `ExportCancellationToken`, and atomic temp-file writer (`ExportFileWriterV2`).
- `XlsxStreamingWriterV2.kt` — Pure streaming OOXML `.xlsx` (`rightToLeft="1"`, frozen top header row `<pane ySplit="1" state="frozen"/>`, `<autoFilter>`, numeric `<c t="n">` with IEEE-754 >15-digit lossless text fallback tracking, and `sheet2.xml` Metadata).
- `DocxStreamingWriterV2.kt` — Pure streaming OOXML WordprocessingML `.docx` (`Cairo` font mapping, `<w:bidi/>`, `<w:rtl/>`, `<w:bidiVisual/>`, repeating `<w:tblHeader/>`, blank decorative signature lines per `O21`, strict XML escaping — zero HTML masquerade).
- `CsvAndTextWriterV2.kt` — RFC 4180 UTF-8 CSV (optional BOM + strict formula neutralization for string cells starting with `=`, `+`, `-`, `@`, `\t`, `\r` while leaving typed numeric values untouched) + Arabic summary text exporter with provenance/as-of/warning header.

## 1. Run the Isolated P6 JUnit 4 Test Suite

From the `source/` directory:

```bash
gradle --no-daemon :app:testDebugUnitTest \
  --tests "com.mohammedsamir.halaqati.documents.reports.v2.export.ReportExportersV2Test"
```

This verifies:
1. All **19 report families** generate valid `.xlsx`, `.docx`, `.csv`, and `.txt` files (unzipped via `ZipInputStream`, parsed with `DocumentBuilderFactory`, deterministic SHA-256 `artifactHash`).
2. **121-row stress test** proving all 121 rows are written to XLSX, DOCX, and CSV with zero silent truncation (`T13`/`T09`).
3. **CSV formula injection neutralization** (`=SUM(A1)`, `+cmd`, `-1+1`, `@evil`, `\t`, `\r` neutralized; typed numeric `-5` preserved).
4. **Cancellation cleanup** (`ExportCancelledException` leaves zero temp files).
5. **Safe filename sanitization** (no path traversal or unsafe filesystem characters).

## 2. Generate & Inspect All 19-Family Sample Files

Pass `-Dhalaqati.p6.samples.outDir` to materialize all 76 sample files (19 families × 4 formats) into a local inspection directory, then run the lightweight Python verifier:

```bash
mkdir -p out/p6-samples

(cd source && gradle --no-daemon :app:testDebugUnitTest \
  --tests "com.mohammedsamir.halaqati.documents.reports.v2.export.ReportExportersV2Test" \
  -Dhalaqati.p6.samples.outDir="$(cd .. && pwd)/out/p6-samples")

python3 report-engine-v2-sandbox/p6-samples/verify-p6-samples.py out/p6-samples
```

## 3. Manual OOXML Inspection Commands

```bash
# Inspect XLSX ZIP layout and RTL/frozen-pane/autoFilter XML
unzip -l out/p6-samples/recitation-matrix_*.xlsx
unzip -p out/p6-samples/recitation-matrix_*.xlsx xl/worksheets/sheet1.xml | head -c 1200
unzip -p out/p6-samples/recitation-matrix_*.xlsx xl/worksheets/sheet2.xml

# Inspect DOCX ZIP layout, Cairo styles, and WordprocessingML RTL/tblHeader
unzip -l out/p6-samples/recitation-matrix_*.docx
unzip -p out/p6-samples/recitation-matrix_*.docx word/styles.xml
unzip -p out/p6-samples/recitation-matrix_*.docx word/document.xml | head -c 1200
```
