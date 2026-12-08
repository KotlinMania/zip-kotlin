// port-lint: tests write.rs
package io.github.kotlinmania.zip.write

import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.new
import io.github.kotlinmania.rustlang.core.io.cursor.Cursor
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.zip.compression.CompressionMethod
import io.github.kotlinmania.zip.compression.CompressionMethod.Bzip2
import io.github.kotlinmania.zip.compression.CompressionMethod.Stored
import io.github.kotlinmania.zip.result.ZipResult
import io.github.kotlinmania.zip.types.DateTime
import io.github.kotlinmania.zip.zipcrypto.intoInner

// Types for creating ZIP archives

public class WriteBzip2InlineTests {
    @kotlin.test.Test
    public fun testFuzzFailure20240608(): ZipResult<Unit> {
        val SYMLINK_PATH: String = "PK\u0006\u0006K\u0006\u0006\u0006\u0000\u0000\u0000\u0000\u0018\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0001\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0001\u0000\u0000PK\u0001\u0002,\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0001\u0000\u0000PK\u0001\u0002,\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000l\u0000\u0000\u0000\u0000\u0000\u0000PK\u0006\u0007P\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0001\u0000\u0000"
        var writer = ZipWriter.new(Cursor.new(Vec.new()))
        writer.setFlushOnFinishFile(false)
        val subWriter = run {
            var writer1 = ZipWriter.new(Cursor.new(Vec.new()))
            writer1.setFlushOnFinishFile(false)
            val options = ZipResult.default().let { structBase0 -> FileOptions(compressionMethod = Bzip2, compressionLevel = null, lastModifiedTime = when (val tryResult = DateTime.fromDateAndTime(1980u.toUShort(), 5u.toUByte(), 20u.toUByte(), 21u.toUByte(), 0u.toUByte(), 57u.toUByte())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }, permissions = null, largeFile = false, encryptWith = null, extendedOptions = ExtendedFileOptions(extraData = Vec.new().into(), centralExtraData = Vec.new().into()), alignment = 2048u.toUShort()) }
            when (val tryResult = writer1.addSymlinkFromPath(SYMLINK_PATH, "||\u0000\u0000\u0000\u0000", options)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
            writer1 = when (val tryResult = ZipWriter.newAppend(when (val tryResult = writer1.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }.intoInner())) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
            when (val tryResult = writer1.deepCopyFileFromPath(SYMLINK_PATH, "")) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
            writer1 = when (val tryResult = ZipWriter.newAppend(when (val tryResult = writer1.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }.intoInner())) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
            when (val tryResult = writer1.abortFile()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
            writer1
        }
        when (val tryResult = writer.mergeArchive(when (val tryResult = subWriter.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        writer = when (val tryResult = ZipWriter.newAppend(when (val tryResult = writer.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }.intoInner())) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        when (val tryResult = writer.deepCopyFileFromPath(SYMLINK_PATH, "foo")) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        when (val tryResult = writer.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        return Result.Ok(Unit)
    }

    @kotlin.test.Test
    public fun testFuzzCrash20240617b(): ZipResult<Unit> {
        val writer = ZipWriter.new(Cursor.new(Vec.new()))
        writer.setFlushOnFinishFile(false)
        val subWriter7 = run {
            val writer1 = ZipWriter.new(Cursor.new(Vec.new()))
            writer1.setFlushOnFinishFile(false)
            val subWriter6 = run {
                val writer2 = ZipWriter.new(Cursor.new(Vec.new()))
                writer2.setFlushOnFinishFile(false)
                val subWriter5 = run {
                    val writer3 = ZipWriter.new(Cursor.new(Vec.new()))
                    writer3.setFlushOnFinishFile(false)
                    val subWriter4 = run {
                        var writer4 = ZipWriter.new(Cursor.new(Vec.new()))
                        writer4.setFlushOnFinishFile(false)
                        val subWriter3 = run {
                            var writer5 = ZipWriter.new(Cursor.new(Vec.new()))
                            writer5.setFlushOnFinishFile(false)
                            val subWriter2 = run {
                                var writer6 = ZipWriter.new(Cursor.new(Vec.new()))
                                writer6.setFlushOnFinishFile(false)
                                val subWriter1 = run {
                                    var writer7 = ZipWriter.new(Cursor.new(Vec.new()))
                                    writer7.setFlushOnFinishFile(false)
                                    val subWriter = run {
                                        val writer8 = ZipWriter.new(Cursor.new(Vec.new()))
                                        writer8.setFlushOnFinishFile(false)
                                        val options = ZipResult.default().let { structBase1 -> FileOptions(compressionMethod = Stored, compressionLevel = null, lastModifiedTime = when (val tryResult = DateTime.fromDateAndTime(1981u.toUShort(), 1u.toUByte(), 1u.toUByte(), 0u.toUByte(), 0u.toUByte(), 21u.toUByte())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }, permissions = 16908288, largeFile = false, encryptWith = null, extendedOptions = ExtendedFileOptions(extraData = Vec.new().into(), centralExtraData = Vec.new().into()), alignment = 20555u.toUShort()) }
                                        when (val tryResult = writer8.startFileFromPath("\u0000\u0007\u0001\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0001\u0000\u0000PK\u0001\u0002;\u001a\u0018\u001aUT\t.........................\u0000u", options)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
                                        writer8
                                    }
                                    when (val tryResult = writer7.mergeArchive(when (val tryResult = subWriter.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
                                    val options1 = ZipResult.default().let { structBase2 -> FileOptions(compressionMethod = CompressionMethod.Bzip2, compressionLevel = 5, lastModifiedTime = when (val tryResult = DateTime.fromDateAndTime(2055u.toUShort(), 7u.toUByte(), 7u.toUByte(), 3u.toUByte(), 6u.toUByte(), 6u.toUByte())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }, permissions = null, largeFile = false, encryptWith = null, extendedOptions = ExtendedFileOptions(extraData = Vec.new().into(), centralExtraData = Vec.new().into()), alignment = 0u.toUShort()) }
                                    when (val tryResult = writer7.startFileFromPath("\u0000\u0000\u0000\u0000..\u0000\u0000\u0000\u0000\u0000PK\u0006\u0006K\u0006\u0006\u0006\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0001\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0001\u0000\u0000PK\u0001\u001e,\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0008\u0000*\u0000\u0000\u0001PK\u0006\u0007PK\u0006\u0006\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000}K\u0002\u0006", options1)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
                                    writer7 = when (val tryResult = ZipWriter.newAppend(when (val tryResult = writer7.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }.intoInner())) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
                                    writer7
                                }
                                when (val tryResult = writer6.mergeArchive(when (val tryResult = subWriter1.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
                                writer6 = when (val tryResult = ZipWriter.newAppend(when (val tryResult = writer6.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }.intoInner())) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
                                writer6
                            }
                            when (val tryResult = writer5.mergeArchive(when (val tryResult = subWriter2.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
                            writer5 = when (val tryResult = ZipWriter.newAppend(when (val tryResult = writer5.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }.intoInner())) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
                            writer5
                        }
                        when (val tryResult = writer4.mergeArchive(when (val tryResult = subWriter3.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
                        writer4 = when (val tryResult = ZipWriter.newAppend(when (val tryResult = writer4.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }.intoInner())) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
                        writer4
                    }
                    when (val tryResult = writer3.mergeArchive(when (val tryResult = subWriter4.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
                    writer3
                }
                when (val tryResult = writer2.mergeArchive(when (val tryResult = subWriter5.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
                writer2
            }
            when (val tryResult = writer1.mergeArchive(when (val tryResult = subWriter6.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
            writer1
        }
        when (val tryResult = writer.mergeArchive(when (val tryResult = subWriter7.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        when (val tryResult = writer.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        return Result.Ok(Unit)
    }

    @kotlin.test.Test
    public fun fuzzCrash20240717(): ZipResult<Unit> {
        val writer = ZipWriter.new(Cursor.new(Vec.new()))
        writer.setFlushOnFinishFile(false)
        val options = ZipResult.default().let { structBase3 -> FileOptions(compressionMethod = CompressionMethod.Bzip2, compressionLevel = null, lastModifiedTime = when (val tryResult = DateTime.fromDateAndTime(2095u.toUShort(), 2u.toUByte(), 16u.toUByte(), 21u.toUByte(), 0u.toUByte(), 1u.toUByte())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }, permissions = 84238341, largeFile = true, encryptWith = null, extendedOptions = ExtendedFileOptions(extraData = Vec.from(listOf(117, 99, 6, 0, 0, 0, 0, 0, 0, 0, 2, 1, 0, 0, 2, 0, 0, 0)).into(), centralExtraData = Vec.new().into()), alignment = 65535u.toUShort()) }
        when (val tryResult = writer.startFileFromPath("", options)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        // writer = ZipWriter.newAppend(writer.finishIntoReadable()?.intoInner())?;
        when (val tryResult = writer.deepCopyFileFromPath("", "copy")) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        when (val tryResult = ZipWriter.newAppend(when (val tryResult = writer.finishIntoReadable()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }.intoInner())) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        return Result.Ok(Unit)
    }
}
