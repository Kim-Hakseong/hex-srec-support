# HEX & SREC Record Support

A JetBrains IDE plugin providing editor support for **Intel HEX** (`.hex`, `.ihex`, `.ihx`) and **Motorola S-record** (`.srec`, `.s19`, `.s28`, `.s37`, `.mot`) firmware images across CLion, IntelliJ IDEA, and all IntelliJ Platform IDEs (`2026.2+`).

## Features

- **Per-field syntax highlighting** for start marker, byte count, address, record type, data, and checksum, customizable under **Settings | Editor | Color Scheme | HEX & S-record**.
- **Live record validation** covering start character, hex digits/even length, byte counts, checksums, record types, S5/S6 data record counts, overlapping address ranges, missing end records, and trailing records after EOF.
- **One-click checksum repair** via the **Fix checksum** intention action (applied as a single undoable write command).
- **Memory-map Structure view** displaying merged contiguous address segments (`0xSTART–0xEND (N bytes)`) and the firmware start address (`Start address 0xADDR`), with navigation to source lines.
- **Large-file friendly** background analysis (`ExternalAnnotator`) and lightweight PSI representation.

## Requirements

- JDK 21 (e.g., `JAVA_HOME=/path/to/jdk-21`)

## Build

```bash
./gradlew --no-daemon buildPlugin
```

The distributable plugin archive is generated in `build/distributions/hex-srec-support-0.1.0.zip`.

## Test

Run unit and IntelliJ Platform tests on IntelliJ 2026.2.6 (default) and 2026.3.2 EAP (`263.9005.22`):

```bash
./gradlew --no-daemon test -PplatformVersion=2026.2.6
./gradlew --no-daemon test -PplatformVersion=263.9005.22
```

Verify plugin compatibility with JetBrains Plugin Verifier:

```bash
./gradlew --no-daemon verifyPlugin
```

## License

Licensed under the [Apache License, Version 2.0](LICENSE).

## Installation

- **From JetBrains Marketplace:** Settings → Plugins → Marketplace → search "HEX & SREC Record Support". Marketplace page: https://plugins.jetbrains.com/plugin/37332-hex--srec-record-support.
- **From disk:** download the zip from this repository's Releases (or build it with `./gradlew buildPlugin`, output in `build/distributions/`), then Settings → Plugins → ⚙ → Install Plugin from Disk…

## Links

- Source: https://github.com/Kim-Hakseong/hex-srec-support
- Issues: https://github.com/Kim-Hakseong/hex-srec-support/issues
- JetBrains Marketplace: https://plugins.jetbrains.com/plugin/37332-hex--srec-record-support
