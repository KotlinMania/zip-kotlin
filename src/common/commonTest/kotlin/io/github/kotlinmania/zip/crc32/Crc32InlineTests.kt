// port-lint: tests crc32.rs
package io.github.kotlinmania.zip.crc32

// Helper module to compute a CRC32 checksum

public class Crc32InlineTests {
    @kotlin.test.Test
    public fun testEmptyReader() {
        val data: List<UByte> = "".encodeToByteArray().map { it.toUByte() }
        val buf = MutableList(1) { 0 }
        val reader = Crc32Reader.new(data, 0u, false)
        check(reader.read(buf).unwrap() == 0)
        val reader1 = Crc32Reader.new(data, 1u, false)
        check(reader1.read(buf).unwrapErr().toString().contains("Invalid checksum"))
    }

    @kotlin.test.Test
    public fun testByteByByte() {
        val data: List<UByte> = "1234".encodeToByteArray().map { it.toUByte() }
        val buf = MutableList(1) { 0 }
        val reader = Crc32Reader.new(data, 0x9be3e0a3u, false)
        check(reader.read(buf).unwrap() == 1)
        check(reader.read(buf).unwrap() == 1)
        check(reader.read(buf).unwrap() == 1)
        check(reader.read(buf).unwrap() == 1)
        check(reader.read(buf).unwrap() == 0)
        // Can keep reading 0 bytes after the end
        check(reader.read(buf).unwrap() == 0)
    }

    @kotlin.test.Test
    public fun testZeroRead() {
        val data: List<UByte> = "1234".encodeToByteArray().map { it.toUByte() }
        val buf = MutableList(5) { 0 }
        val reader = Crc32Reader.new(data, 0x9be3e0a3u, false)
        check(reader.read(buf.subList(0, 0)).unwrap() == 0)
        check(reader.read(buf).unwrap() == 4)
    }
}
