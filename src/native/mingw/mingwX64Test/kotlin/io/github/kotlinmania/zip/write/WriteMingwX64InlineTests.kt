// port-lint: tests write.rs
package io.github.kotlinmania.zip.write

import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.zip.compression.CompressionMethod.Bzip2
import io.github.kotlinmania.zip.compression.CompressionMethod.Deflate64

// Types for creating ZIP archives

public class WriteMingwX64InlineTests {
    @kotlin.test.Test
    public fun pathToString() {
        val path = PathBuf.new()
        path.push("C:\\")
        path.push("windows")
        path.push("..")
        path.push(".")
        path.push("system32")
        val pathStr = pathToString(path)
        check(pathStr == "system32")
    }
}
