package io.github.kotlinmania.zip.verification

import io.github.kotlinmania.zip.*

/** Tests real archive APIs against independently generated ZIP/DEFLATE inputs. */
object ZipCoreCheck {
    private fun unhex(s: String): ByteArray = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun hex(b: ByteArray): String = b.joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
    private fun fails(block: () -> Unit) { check(runCatching(block).isFailure) }

    @JvmStatic
    fun main(args: Array<String>) {
        val external = unhex(args[0])
        val payload = unhex(args[1])
        val crcBad = unhex(args[2])
        val unsupported = unhex(args[3])
        val truncated = unhex(args[4])
        val archive = ZipArchive.new(external).getOrThrow()
        check(archive.len() == 3)
        val file = archive.byName("deflated.txt").getOrThrow()
        val first = ByteArray(7)
        check(file.read(first) == 7)
        check(first.contentEquals(payload.copyOfRange(0, 7)))
        check(file.readToEnd().contentEquals(payload.copyOfRange(7, payload.size)))
        check(file.read(ByteArray(1)) == 0)
        check(file.readToEnd().isEmpty())
        check(archive.byName("stored.txt").getOrThrow().readToEnd().contentEquals(payload))
        check(archive.byName("empty.txt").getOrThrow().readToEnd().isEmpty())
        val raw = archive.byIndexRaw(0).getOrThrow()
        val compressed = raw.readToEnd()
        check(compressed.size.toULong() == raw.compressedSize())
        val corrupted = compressed.copyOf()
        corrupted[0] = 7 // RFC1951 reserved block type.
        fails { Decompressor.new(corrupted, CompressionMethod.Deflated).getOrThrow().read(ByteArray(payload.size)) }
        fails { Decompressor.new(byteArrayOf(3), CompressionMethod.Deflated).getOrThrow().read(ByteArray(1)) }
        val exact = archive.byIndex(0).getOrThrow()
        fails { exact.readExact(ByteArray(payload.size + 1)) }
        check(exact.read(ByteArray(1)) == 0)
        check(archive.byName("missing").isFailure)
        val badCrcFile = ZipArchive.new(crcBad).getOrThrow().byIndex(0).getOrThrow()
        check(badCrcFile.read(ByteArray(1)) == 1) // CRC errors occur at end of stream.
        fails { badCrcFile.readToEnd() }
        val odd = ZipArchive.new(unsupported).getOrThrow()
        check(odd.byIndex(0).isFailure)
        check(odd.byIndexRaw(0).isSuccess)
        check(ZipArchive.new(truncated).isFailure)
        fails { file.read(ByteArray(2), -1, 1) }
        val source = ByteArrayZipSource(byteArrayOf(1))
        check(source.read(ByteArray(1)) == 1)
        check(source.read(ByteArray(0)) == 0)
        fails { source.readExact(ByteArray(1), 0, -1) }
        val streamed = readZipFileFromStream(ByteArrayZipSource(external)).getOrThrow()!!
        check(streamed.readToEnd().contentEquals(payload))
        val writer = ZipWriter.new()
        check(writer.startFile("bad", SimpleFileOptions().compressionMethod(CompressionMethod.Bzip2)).isFailure)
        for (method in SUPPORTED_COMPRESSION_METHODS) {
            val name = if (method == CompressionMethod.Stored) "stored.txt" else "deflated.txt"
            writer.startFile(name, SimpleFileOptions().compressionMethod(method)).getOrThrow()
            check(writer.write(payload, -1, 1).isFailure)
            writer.write(payload, 0, 7).getOrThrow()
            writer.write(payload, 7, payload.size - 7).getOrThrow()
        }
        writer.startFile("empty.txt", SimpleFileOptions().compressionMethod(CompressionMethod.Deflated)).getOrThrow()
        writer.finishFile().getOrThrow()
        check(writer.startFile("stored.txt", SimpleFileOptions()).isFailure)
        val result = writer.finish().getOrThrow()
        val reread = ZipArchive.new(result).getOrThrow()
        check(reread.byName("deflated.txt").getOrThrow().readToEnd().contentEquals(payload))
        check(reread.byName("stored.txt").getOrThrow().readToEnd().contentEquals(payload))
        println("ARCHIVE_HEX=" + hex(result))
        println("PASS: stored/deflate input, cursor/EOF, raw entry, stream input, CRC/truncation/unsupported failures, chunked output")
    }
}
