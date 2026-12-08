// port-lint: tests write.rs
package io.github.kotlinmania.zip.write

import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.new
import io.github.kotlinmania.rustlang.core.io.cursor.Cursor
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.zip.compression.CompressionMethod.Bzip2
import io.github.kotlinmania.zip.compression.CompressionMethod.Deflate64
import io.github.kotlinmania.zip.compression.CompressionMethod.Stored
import io.github.kotlinmania.zip.result.ZipResult
import io.github.kotlinmania.zip.types.DateTime

// Types for creating ZIP archives

public class WriteWithoutUnreservedInlineTests {
    @kotlin.test.Test
    public fun testInvalidExtraData(): ZipResult<Unit> {
        val writer = ZipWriter.new(Cursor.new(Vec.new()))
        writer.setFlushOnFinishFile(false)
        val options = ZipResult.default().let { structBase0 -> FileOptions(compressionMethod = Stored, compressionLevel = null, lastModifiedTime = when (val tryResult = DateTime.fromDateAndTime(1980u.toUShort(), 1u.toUByte(), 4u.toUByte(), 6u.toUByte(), 54u.toUByte(), 0u.toUByte())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }, permissions = null, largeFile = false, encryptWith = null, extendedOptions = ExtendedFileOptions(extraData = Vec.new().into(), centralExtraData = Vec.from(listOf(7, 0, 15, 0, 207, 117, 177, 117, 112, 2, 0, 255, 255, 131, 255, 255, 255, 80, 185)).into()), alignment = 32787u.toUShort(), zopfliBufferSize = structBase0.zopfliBufferSize) }
        check(writer.startFileFromPath("", options).isErr())
        return Result.Ok(Unit)
    }

    @kotlin.test.Test
    public fun testInvalidExtraDataUnreserved() {
        val writer = ZipWriter.new(Cursor.new(Vec.new()))
        val options = Unit.let { structBase1 -> FileOptions(compressionMethod = Stored, compressionLevel = null, lastModifiedTime = DateTime.fromDateAndTime(2021u.toUShort(), 8u.toUByte(), 8u.toUByte(), 1u.toUByte(), 0u.toUByte(), 29u.toUByte()).unwrap(), permissions = null, largeFile = true, encryptWith = null, extendedOptions = ExtendedFileOptions(extraData = Vec.new().into(), centralExtraData = Vec.from(listOf(1, 41, 4, 0, 1, 255, 245, 117, 117, 112, 5, 0, 80, 255, 149, 255, 247)).into()), alignment = 4103u.toUShort(), zopfliBufferSize = structBase1.zopfliBufferSize) }
        check(writer.startFileFromPath("", options).isErr())
    }
}
