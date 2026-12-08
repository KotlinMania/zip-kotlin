// port-lint: tests cp437.rs
package io.github.kotlinmania.zip.cp437

import io.github.kotlinmania.rustlang.alloc.string.fromUtf8String
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.str.fromUtf8

// Convert a string in IBM codepage 437 to UTF-8

public class Cp437InlineTests {
    @kotlin.test.Test
    public fun toCharValid() {
        for (i in 0x00u until 0x100u) {
            toChar(i.toUByte())
        }
    }

    @kotlin.test.Test
    public fun ascii() {
        for (i in 0x00 until 0x80) {
            check(toChar(i.toUByte()) == i.toInt().toChar())
        }
    }

    // invalidFromUtf8 was added in rust 1.72
    @kotlin.test.Test
    public fun exampleSlice() {
        val data = "Curaao".encodeToByteArray()
        check(fromUtf8(data).isErr())
        check(data.fromCp437() == "Curaçao")
    }

    @kotlin.test.Test
    public fun exampleVec() {
        val data = Vec.from(listOf(0xCC, 0xCD, 0xCD, 0xB9))
        check(fromUtf8String(data.clone()).isErr())
        check(data.fromCp437() == "╠══╣")
    }
}
