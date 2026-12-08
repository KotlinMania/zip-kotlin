// port-lint: tests compression.rs
package io.github.kotlinmania.zip.compression

import io.github.kotlinmania.rustlang.alloc.string.RustAllocString

// Possible ZIP compression methods.

public class CompressionInlineTests {
    @kotlin.test.Test
    public fun fromEqTo() {
        for (v in 0u until (UShort.MAX_VALUE.toUInt() + 1u)) {
            val from = CompressionMethod.parseFromU16(v.toUShort())
            val to = from.serializeToU16().toUInt()
            check(v == to)
        }
    }

    @kotlin.test.Test
    public fun toEqFrom() {
        fun checkMatch(method: CompressionMethod) {
            val to = method.serializeToU16()
            val from = CompressionMethod.parseFromU16(to)
            val back = from.serializeToU16()
            check(to == back)
        }
        for (method in SUPPORTED_COMPRESSION_METHODS) {
            checkMatch(method)
        }
    }

    @kotlin.test.Test
    public fun toDisplayFmt() {
        fun checkMatch(method: CompressionMethod) {
            val debugStr = RustAllocString.from("$method")
            val displayStr = RustAllocString.from("$method")
            check(debugStr == displayStr)
        }
        for (method in SUPPORTED_COMPRESSION_METHODS) {
            checkMatch(method)
        }
    }
}
