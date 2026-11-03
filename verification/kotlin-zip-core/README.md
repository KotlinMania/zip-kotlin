# Bounded common Kotlin ZIP repair

The supported in-memory codec profile is STORED and raw DEFLATE. Other method identifiers remain representable, but reading/writing them now returns UnsupportedArchive instead of returning compressed bytes as file contents. This is not full parity with every optional feature enabled by upstream Cargo defaults.

## Provenance and mapping

- Original source: `tmp/zip/src/compression.rs` Decompressor variants/new/read, `tmp/zip/src/read.rs` make_reader and CRC wrapper, and `tmp/zip/src/write.rs` DEFLATE writer/finalization.
- `tmp/zip/Cargo.toml` declares optional `flate2 = 1.0`, disables its default features and enables `flate2/rust_backend` through ZIP's deflate feature. The corresponding existing port is `io.github.kotlinmania:flate2-kotlin:0.1.1`; it is now in zip-commonMain's dependency bundle. The repair uses that port's raw Compress/Decompress APIs with zlibHeader=false. No platform compression, Java API, actual wrapper or new FFI was added.
- The existing `/Volumes/stuff/Projects/kotlinmania/rust-kotlin` checkout is the Rust-transpiler IntelliJ plugin. Its existing distribution successfully translated the original compression.rs (11 items) to `build/zip-conversion-01/CompressionCandidate.kt`. The command, distribution SHA256 and output are recorded there. No converter sources were modified.
- That candidate still imports unresolved `io.github.kotlinmania.std.io`/`std.fmt` and emits unqualified decoder types. Its import conversion does not establish usable dependency bindings. It was inspected as a candidate, not substituted for production code or accepted as correctness evidence.

## Changes

All implementation changes are in existing commonMain files. Raw DEFLATE uses flate2-kotlin. Entry reads advance their cursor, raw reads preserve compressed bytes, CRC/size validation occurs at end of consumption, and write finalization records actual compressed/uncompressed sizes. The decoder rejects malformed streams; unsupported codecs and encrypted readers are rejected explicitly. Input/output ranges and in-memory compressed bounds are checked.

The existing in-memory API buffers entry payloads; this work does not claim streaming-memory bounds, encrypted ZIP support, every ZIP64 path, every optional codec, or full test parity for the entire Rust crate. Upstream's optional deflate64/bzip2/lzma/zstd/xz/AES implementations are outside this bounded repair and remain incomplete. FileOptions' existing default storage choice is preserved; DEFLATE is explicitly selected by the tooling consumer.

## Validation

From zip-kotlin: `python3 verification/kotlin-zip-core/check.py`.

This local script compiles every actual commonMain Kotlin source with common-source metadata and warnings as errors to `build/zip-conversion-01/zip-core.jar`. Tests compile separately and consume that production jar. No methods are stripped or replaced for compilation. Existing local dependency JARs are used directly; no download, Gradle task, publication or Maven installation occurs.

Tests cover independently generated Python STORED/DEFLATED ZIPs, Kotlin-to-Python archive interoperability/CRC checks, empty DEFLATE entries, partial reads/EOF, raw entries, sequential stream reads, checksum failures at EOF, malformed/truncated DEFLATE, malformed ZIPs, invalid ranges, duplicate names and unsupported codecs. Logs and source/dependency hashes are in zip-check-result.json and adjacent logs under the build directory. All passed after the final source changes.

The resulting production-classpath.txt lets rust-lang-kotlin consume the local production artifact directly. No local Maven publication is necessary. Broad Gradle/Swift/platform campaigns and remote CI were not run.

The temporary copied translator JARs were subsequently removed at the user's direction. The saved converter command is historical evidence of that run, not an instruction to recreate tool libraries here. Future converter invocation must use the tool in its own rust-kotlin checkout/native CLI. No translator source or library remains scaffolded in this consumer.
