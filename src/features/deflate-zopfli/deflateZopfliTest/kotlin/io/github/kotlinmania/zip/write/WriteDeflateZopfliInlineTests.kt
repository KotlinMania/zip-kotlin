// port-lint: tests write.rs
package io.github.kotlinmania.zip.write

import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.new
import io.github.kotlinmania.rustlang.core.io.cursor.Cursor
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.zip.compression.CompressionMethod
import io.github.kotlinmania.zip.result.ZipResult

// Types for creating ZIP archives

public class WriteDeflateZopfliInlineTests {
    @kotlin.test.Test
    public fun zopfliEmptyWrite(): ZipResult<Unit> {
        var options = FileOptions.default()
        options = options.compressionMethod(CompressionMethod.default()).compressionLevel(264)
        val writer = ZipWriter.new(Cursor.new(Vec.new()))
        writer.startFile("", options).unwrap()
        writer.writeAll(listOf()).unwrap()
        writer.writeAll(listOf()).unwrap()
        return Result.Ok(Unit)
    }
}
