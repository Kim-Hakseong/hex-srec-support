# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.1.0] - 2026-12-13

### Added
- File type and language support for Intel HEX (`.hex`, `.ihex`, `.ihx`) and Motorola S-record (`.srec`, `.s19`, `.s28`, `.s37`, `.mot`).
- Per-field syntax highlighting (`START`, `COUNT`, `ADDRESS`, `TYPE`, `DATA`, `CHECKSUM`) with an incremental-safe lexer and `HEX & S-record` color settings page.
- Live record validation annotator reporting start, hex, length, checksum, type, record-count, overlap, missing-EOF, and after-EOF issues.
- `Fix checksum` quick fix for records with incorrect checksums in a single undoable write command.
- Memory-map Structure view displaying merged contiguous segments and start address with navigation to source lines.
