// port-lint: tests write.rs
package io.github.kotlinmania.zip.write

import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.new
import io.github.kotlinmania.rustlang.core.io.cursor.Cursor
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.zip.compression.CompressionMethod.Deflate64
import io.github.kotlinmania.zip.result.ZipResult
import io.github.kotlinmania.zip.types.DateTime

// Types for creating ZIP archives

public class WriteDeflate64InlineTests {
    @kotlin.test.Test
    public fun testFuzzCrash20240613a(): ZipResult<Unit> {
        val writer = ZipWriter.new(Cursor.new(Vec.new()))
        writer.setFlushOnFinishFile(false)
        val options = ZipResult.default().let { structBase0 -> FileOptions(compressionMethod = Deflate64, compressionLevel = null, lastModifiedTime = when (val tryResult = DateTime.fromDateAndTime(2039u.toUShort(), 4u.toUByte(), 17u.toUByte(), 6u.toUByte(), 18u.toUByte(), 19u.toUByte())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }, permissions = null, largeFile = true, encryptWith = null, extendedOptions = ExtendedFileOptions(extraData = Vec.new().into(), centralExtraData = Vec.new().into()), alignment = 4u.toUShort()) }
        when (val tryResult = writer.addDirectoryFromPath("", options)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        when (val tryResult = writer.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        return Result.Ok(Unit)
    }
}
