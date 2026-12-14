# HEX & SREC Record Support

## Summary
Editor highlighting, live record validation with one-click checksum fixes, and a memory-map Structure view for Intel HEX and Motorola S-record firmware images.

## Description
HEX & SREC Record Support brings dedicated editor tooling for Intel HEX and Motorola S-record firmware images to CLion, IntelliJ IDEA, and all JetBrains IntelliJ-based IDEs.

**Key features:**
- **Per-field syntax highlighting:** Distinct, customizable colors for start marker, byte count, address, record type, data payload, and checksum fields.
- **Live record validation and one-click fix:** Reports start-marker, hex, byte-count, record-type, checksum, S5/S6 record-count, overlap, and end-of-file issues, with a one-click **Fix checksum** quick fix.
- **Memory-map Structure view:** Summarizes merged contiguous memory ranges with byte counts and the image start address.

**Supported extensions:** `.hex`, `.ihex`, `.ihx`, `.srec`, `.s19`, `.s28`, `.s37`, `.mot`.

## Tags
- Embedded
- Firmware
- File Formats

## How to use
1. Open any `.hex`, `.ihex`, `.ihx`, `.srec`, `.s19`, `.s28`, `.s37`, or `.mot` file in your JetBrains IDE.
2. Inspect per-field syntax highlighting and customize colors under **Settings | Editor | Color Scheme | HEX & S-record**.
3. Hover over highlighted errors or warnings to view diagnostic details; press **Alt+Enter** on a checksum error and select **Fix checksum** to update the line in one undoable step.
4. Open the **Structure** tool window (**Alt+7** / **Cmd+7**) to inspect merged memory segments and the start address, and click an entry to jump to its record.

## Compatibility
- Compatible with JetBrains IntelliJ Platform IDEs version **2026.2+** (build `262` and newer, including CLion, IntelliJ IDEA, and other IntelliJ-based IDEs).

## Links
- Vendor: [testbench.tools](https://testbench.tools)
- Source code: https://github.com/Kim-Hakseong/hex-srec-support
- Issue tracker: https://github.com/Kim-Hakseong/hex-srec-support/issues
