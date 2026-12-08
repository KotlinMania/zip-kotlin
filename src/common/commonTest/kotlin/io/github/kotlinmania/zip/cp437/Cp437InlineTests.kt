// port-lint: tests cp437.rs
package io.github.kotlinmania.zip.cp437

// Convert a string in IBM codepage 437 to UTF-8

public class Cp437InlineTests {
    @kotlin.test.Test
    public fun toCharValid() {
        for (i in 0x00u until 0x100) {
            toChar(i.toUByte())
        }
    }

    @kotlin.test.Test
    public fun ascii() {
        for (i in 0x00 until 0x80) {
            check(toChar(i) == i.toInt().toChar())
        }
    }

    // invalidFromUtf8 was added in rust 1.72
    @kotlin.test.Test
    public fun exampleSlice() {
        val data = "Curaao".encodeToByteArray()
        check(String.fromUtf8(data).isErr())
        check(data.fromCp437() == "Curaçao")
    }

    @kotlin.test.Test
    public fun exampleVec() {
        val data = mutableListOf(0xCC, 0xCD, 0xCD, 0xB9)
        check(String.fromUtf8(data.toMutableList()).isErr())
        check(data.fromCp437() == "╠══╣")
    }
}
