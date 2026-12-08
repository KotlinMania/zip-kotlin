// port-lint: source read/lzma.rs
package io.github.kotlinmania.zip.read.lzma

import io.github.kotlinmania.lzmars.decompress.Options
import io.github.kotlinmania.lzmars.decompress.Stream
import io.github.kotlinmania.lzmars.decompress.UnpackedSize
import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.io.bufread.BufRead
import io.github.kotlinmania.rustlang.alloc.io.error.new
import io.github.kotlinmania.rustlang.alloc.io.read.Read
import io.github.kotlinmania.rustlang.core.io.error.Error
import io.github.kotlinmania.rustlang.core.io.error.ErrorKind
import io.github.kotlinmania.rustlang.core.io.error.Result
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

public val OPTIONS: Options = Options(unpackedSize = UnpackedSize.ReadFromHeader, memlimit = null, allowIncomplete = true)

public open class LzmaDecoder<R> internal constructor(
    public var compressedReader: R,
    streamCtorArg: Stream<VecDeque<UByte, Global>>,
) {
    public var stream: Stream<VecDeque<UByte, Global>> = streamCtorArg
        internal set

    override fun toString(): String = "LzmaDecoder(compressedReader=$compressedReader, stream=$stream)"

    public companion object {
        public operator fun <R> invoke(
            compressedReader: R,
            stream: Stream<VecDeque<UByte, Global>>,
        ): LzmaDecoder<R> = LzmaDecoder<R>(
            compressedReader = compressedReader,
            streamCtorArg = stream,
        )

        public fun <R : Read<R>> new(inner: R): LzmaDecoder<R> = LzmaDecoder(compressedReader = inner, stream = Stream.newWithOptions(OPTIONS, VecDeque.new()))
    }
}

public fun <R : Read<R>> LzmaDecoder<R>.intoInner(): R = this.compressedReader

public fun <R : BufRead> LzmaDecoder<R>.read(buf: MutableList<UByte>): Result<Int> {
    var bytesRead = when (val tryResult = when (val tryResult = this.stream.getOutputMut().okOr(Error.new(ErrorKind.InvalidData, "Invalid LZMA stream"))) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<Int, io.github.kotlinmania.rustlang.core.io.error.Error>(tryResult.errValue()) }.read(buf)) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<Int, io.github.kotlinmania.rustlang.core.io.error.Error>(tryResult.errValue()) }
    while (bytesRead < buf.size) {
        val compressedBytes = when (val tryResult = this.compressedReader.fillBuf()) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<Int, io.github.kotlinmania.rustlang.core.io.error.Error>(tryResult.errValue()) }
        if (compressedBytes.isEmpty()) {
            break
        }
        when (val tryResult = this.stream.writeAll(compressedBytes)) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<Int, io.github.kotlinmania.rustlang.core.io.error.Error>(tryResult.errValue()) }
        bytesRead += when (val tryResult = this.stream.getOutputMut().unwrap().read(buf.subList(bytesRead, buf.size))) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<Int, io.github.kotlinmania.rustlang.core.io.error.Error>(tryResult.errValue()) }
    }
    return RustResult.Ok<Int, io.github.kotlinmania.rustlang.core.io.error.Error>(bytesRead)
}
