# ADR 0008 — File-backed Office import and bounded document output

- Status: Accepted direction; streaming implementation and tests pending.
- Date: 31 December 2026.

## Context
The current Office importer reads the entire compressed archive into a ByteArray and applies 12 MiB compressed/10 MiB expanded limits. This prevents large Office documents and creates unnecessary Android heap pressure.

## Decision
DOCX/XLSX/CSV/TXT intake must use a file/stream-backed path. The importer stages only required OOXML parts into app-private temporary files using streaming ZIP reads, validates archive paths and duplicate entries, uses secure pull parsing, and checks real available storage with a reserve. Temporary parts are deleted in all exit paths, including cancellation and parse failure.

The Office editor still has an explicit structured-output/editor memory budget. That content/UI budget is not a hidden upload-byte cap. If extracted editable text cannot fit the editor, the UI must offer a clear artifact/stream workflow instead of silently truncating it.

Spreadsheet formulas are imported as literal text and never evaluated. XML external entities and DTDs remain disabled. PDF import is unavailable until a licensed, verified extraction/OCR engine is added; the UI must continue to say so rather than pretending extraction succeeded.

## Consequences
- No unbounded whole-archive read into memory on the live import path.
- Available-storage checks and bounded buffers are mandatory.
- Parser, document-body and workbook-structure limits must be distinguished and explained.
- Tests include large compressed archives, expansion, duplicate/unsafe ZIP paths, cancellation, cleanup, malformed XML and oversized editor output.
