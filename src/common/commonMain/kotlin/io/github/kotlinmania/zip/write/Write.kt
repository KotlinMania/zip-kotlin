// port-lint: source write.rs
@file:OptIn(ExperimentalUnsignedTypes::class)

package io.github.kotlinmania.zip.write

import io.github.kotlinmania.arbitrary.Arbitrary
import io.github.kotlinmania.arbitrary.Unstructured
import io.github.kotlinmania.bzip2.write.BzEncoder
import io.github.kotlinmania.crc32fast.Hasher
import io.github.kotlinmania.flate2.Compression
import io.github.kotlinmania.flate2.deflate.bufread.DeflateEncoder
import io.github.kotlinmania.indexmap.IndexMap
import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.io.buffered.bufwriter.BufWriter
import io.github.kotlinmania.rustlang.alloc.io.error.new
import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.fmt.Error
import io.github.kotlinmania.rustlang.core.io.cursor.Cursor
import io.github.kotlinmania.rustlang.core.io.error.ErrorKind
import io.github.kotlinmania.rustlang.core.io.seek.Seek
import io.github.kotlinmania.rustlang.core.io.seek.SeekFrom
import io.github.kotlinmania.rustlang.core.io.write.Write
import io.github.kotlinmania.rustlang.core.marker.PhantomData
import io.github.kotlinmania.rustlang.core.mem.UnresolvedTypeLayout
import io.github.kotlinmania.rustlang.core.mem.replace
import io.github.kotlinmania.rustlang.core.mem.sizeOf
import io.github.kotlinmania.rustlang.core.num.nonzero.NonZeroU64
import io.github.kotlinmania.rustlang.core.ops.controlflow.ControlFlow
import io.github.kotlinmania.rustlang.core.ops.controlflow.ControlFlow.Continue
import io.github.kotlinmania.rustlang.core.ops.range.RangeInclusive
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.getMut
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.xz2.write.XzEncoder
import io.github.kotlinmania.zip.Closed
import io.github.kotlinmania.zip.Storer
import io.github.kotlinmania.zip.compression.CompressionMethod
import io.github.kotlinmania.zip.compression.CompressionMethod.Stored
import io.github.kotlinmania.zip.read.parseSingleExtraField
import io.github.kotlinmania.zip.read.seek
import io.github.kotlinmania.zip.result.ZipError
import io.github.kotlinmania.zip.result.ZipError.InvalidArchive
import io.github.kotlinmania.zip.result.ZipError.UnsupportedArchive
import io.github.kotlinmania.zip.result.ZipResult
import io.github.kotlinmania.zip.spec.ZIP64_BYTES_THR
import io.github.kotlinmania.zip.types.DateTime
import io.github.kotlinmania.zip.types.S_IFREG
import io.github.kotlinmania.zip.types.ZipFileData
import io.github.kotlinmania.zip.types.ZipLocalEntryBlock
import io.github.kotlinmania.zip.unstable.LittleEndianReadExt
import io.github.kotlinmania.zip.zipcrypto.ZipCryptoKeys
import io.github.kotlinmania.zip.zipcrypto.ZipCryptoWriter
import io.github.kotlinmania.zip.zipcrypto.finish
import io.github.kotlinmania.zip.zipcrypto.flush
import io.github.kotlinmania.zip.zipcrypto.intoInner
import io.github.kotlinmania.zip.zipcrypto.write
import io.github.kotlinmania.zopfli.Options
import io.github.kotlinmania.zstd.DEFAULT_COMPRESSION_LEVEL
import io.github.kotlinmania.zstd.compressionLevelRange
import io.github.kotlinmania.zstd.stream.write.Encoder as ZstdEncoder

// Types for creating ZIP archives

public sealed class MaybeEncrypted<W> {
    public data class Unencrypted<W>(public var value: W) : MaybeEncrypted<W>()
    public data class ZipCrypto<W>(public var value: ZipCryptoWriter<W>) : MaybeEncrypted<W>()

    public open fun fmt(f: StringBuilder): Result<Unit, Error> {
        // Don't print W, since it may be a huge Vec<u8>
        return run {
f.append(when (this) {
            is MaybeEncrypted.Unencrypted -> "Unencrypted"
            is MaybeEncrypted.ZipCrypto -> "ZipCrypto"
        })
Result.Ok<Unit, Error>(Unit)
}
    }
}

public fun <W : Write<W>> MaybeEncrypted<W>.write(buf: List<UByte>): Result<Int, io.github.kotlinmania.rustlang.core.io.error.Error> =
    when (this) {
        is MaybeEncrypted.Unencrypted -> {
            val (w) = this
            w.write(buf)
        }
        is MaybeEncrypted.ZipCrypto -> {
            val (w1) = this
            w1.write(buf)
        }
    }

public fun <W : Write<W>> MaybeEncrypted<W>.flush(): Result<Unit, io.github.kotlinmania.rustlang.core.io.error.Error> =
    when (this) {
        is MaybeEncrypted.Unencrypted -> {
            val (w) = this
            w.flush()
        }
        is MaybeEncrypted.ZipCrypto -> {
            val (w1) = this
            w1.flush()
        }
    }

public sealed class GenericZipWriter<W> {
    public class Closed<W>() : GenericZipWriter<W>()
    public class Storer<W> internal constructor(valueCtorArg: MaybeEncrypted<W>) : GenericZipWriter<W>() {
        public var value: MaybeEncrypted<W> = valueCtorArg
            internal set

        public operator fun component1(): MaybeEncrypted<W> = this.value

        public fun copy(value: MaybeEncrypted<W> = this.value): Storer<W> = Storer<W>(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Storer<*>) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun <W> invoke(
                value: MaybeEncrypted<W>,
            ): Storer<W> = Storer<W>(
                valueCtorArg = value,
            )
        }
    }
    public class Deflater<W> internal constructor(valueCtorArg: DeflateEncoder<MaybeEncrypted<W>>) : GenericZipWriter<W>() {
        public var value: DeflateEncoder<MaybeEncrypted<W>> = valueCtorArg
            internal set

        public operator fun component1(): DeflateEncoder<MaybeEncrypted<W>> = this.value

        public fun copy(value: DeflateEncoder<MaybeEncrypted<W>> = this.value): Deflater<W> = Deflater<W>(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Deflater<*>) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun <W> invoke(
                value: DeflateEncoder<MaybeEncrypted<W>>,
            ): Deflater<W> = Deflater<W>(
                valueCtorArg = value,
            )
        }
    }
    public class ZopfliDeflater<W> internal constructor(valueCtorArg: io.github.kotlinmania.zopfli.DeflateEncoder<MaybeEncrypted<W>>) : GenericZipWriter<W>() {
        public var value: io.github.kotlinmania.zopfli.DeflateEncoder<MaybeEncrypted<W>> = valueCtorArg
            internal set

        public operator fun component1(): io.github.kotlinmania.zopfli.DeflateEncoder<MaybeEncrypted<W>> = this.value

        public fun copy(value: io.github.kotlinmania.zopfli.DeflateEncoder<MaybeEncrypted<W>> = this.value): ZopfliDeflater<W> = ZopfliDeflater<W>(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ZopfliDeflater<*>) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun <W> invoke(
                value: io.github.kotlinmania.zopfli.DeflateEncoder<MaybeEncrypted<W>>,
            ): ZopfliDeflater<W> = ZopfliDeflater<W>(
                valueCtorArg = value,
            )
        }
    }
    public class BufferedZopfliDeflater<W> internal constructor(valueCtorArg: BufWriter<io.github.kotlinmania.zopfli.DeflateEncoder<MaybeEncrypted<W>>>) : GenericZipWriter<W>() {
        public var value: BufWriter<io.github.kotlinmania.zopfli.DeflateEncoder<MaybeEncrypted<W>>> = valueCtorArg
            internal set

        public operator fun component1(): BufWriter<io.github.kotlinmania.zopfli.DeflateEncoder<MaybeEncrypted<W>>> = this.value

        public fun copy(value: BufWriter<io.github.kotlinmania.zopfli.DeflateEncoder<MaybeEncrypted<W>>> = this.value): BufferedZopfliDeflater<W> = BufferedZopfliDeflater<W>(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is BufferedZopfliDeflater<*>) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun <W> invoke(
                value: BufWriter<io.github.kotlinmania.zopfli.DeflateEncoder<MaybeEncrypted<W>>>,
            ): BufferedZopfliDeflater<W> = BufferedZopfliDeflater<W>(
                valueCtorArg = value,
            )
        }
    }
    public class Bzip2<W> internal constructor(valueCtorArg: BzEncoder<MaybeEncrypted<W>>) : GenericZipWriter<W>() {
        public var value: BzEncoder<MaybeEncrypted<W>> = valueCtorArg
            internal set

        public operator fun component1(): BzEncoder<MaybeEncrypted<W>> = this.value

        public fun copy(value: BzEncoder<MaybeEncrypted<W>> = this.value): Bzip2<W> = Bzip2<W>(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Bzip2<*>) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun <W> invoke(
                value: BzEncoder<MaybeEncrypted<W>>,
            ): Bzip2<W> = Bzip2<W>(
                valueCtorArg = value,
            )
        }
    }
    public class Zstd<W> internal constructor(valueCtorArg: ZstdEncoder<MaybeEncrypted<W>>) : GenericZipWriter<W>() {
        public var value: ZstdEncoder<MaybeEncrypted<W>> = valueCtorArg
            internal set

        public operator fun component1(): ZstdEncoder<MaybeEncrypted<W>> = this.value

        public fun copy(value: ZstdEncoder<MaybeEncrypted<W>> = this.value): Zstd<W> = Zstd<W>(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Zstd<*>) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun <W> invoke(
                value: ZstdEncoder<MaybeEncrypted<W>>,
            ): Zstd<W> = Zstd<W>(
                valueCtorArg = value,
            )
        }
    }
    public class Xz<W> internal constructor(valueCtorArg: XzEncoder<MaybeEncrypted<W>>) : GenericZipWriter<W>() {
        public var value: XzEncoder<MaybeEncrypted<W>> = valueCtorArg
            internal set

        public operator fun component1(): XzEncoder<MaybeEncrypted<W>> = this.value

        public fun copy(value: XzEncoder<MaybeEncrypted<W>> = this.value): Xz<W> = Xz<W>(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Xz<*>) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun <W> invoke(
                value: XzEncoder<MaybeEncrypted<W>>,
            ): Xz<W> = Xz<W>(
                valueCtorArg = value,
            )
        }
    }

    public open fun fmt(f: StringBuilder): Result<Unit, Error> =
        when (this) {
            is Closed -> run { f.append("Closed"); Result.Ok<Unit, Error>(Unit) }
            is io.github.kotlinmania.zip.Storer -> {
                val (w) = this
                run { f.append("Storer($w)"); Result.Ok<Unit, Error>(Unit) }
            }
            is GenericZipWriter.Deflater -> {
                val (w1) = this
                run { f.append("Deflater(${w1.getRef()})"); Result.Ok<Unit, Error>(Unit) }
            }
            is GenericZipWriter.ZopfliDeflater -> run { f.append("ZopfliDeflater"); Result.Ok<Unit, Error>(Unit) }
            is GenericZipWriter.BufferedZopfliDeflater -> run { f.append("BufferedZopfliDeflater"); Result.Ok<Unit, Error>(Unit) }
            is GenericZipWriter.Bzip2 -> {
                val (w2) = this
                run { f.append("Bzip2(${w2.getRef()})"); Result.Ok<Unit, Error>(Unit) }
            }
            is GenericZipWriter.Zstd -> {
                val (w3) = this
                run { f.append("Zstd(${w3.getRef()})"); Result.Ok<Unit, Error>(Unit) }
            }
            is GenericZipWriter.Xz -> {
                val (w4) = this
                run { f.append("Xz(${w4.getRef()})"); Result.Ok<Unit, Error>(Unit) }
            }
        }

    public open fun prepareNextWriter(compression: CompressionMethod, compressionLevel: Long?, zopfliBufferSize: Int?): ZipResult<SwitchWriterFunction<W>> {
        if (this is Closed) {
            return Result.Err(io.github.kotlinmania.rustlang.core.io.error.Error.new(ErrorKind.BrokenPipe, "ZipWriter was already closed").into())
        }
        return when (compression) {
            CompressionMethod.Stored -> {
                if (compressionLevel != null) {
                    Result.Err(UnsupportedArchive("Unsupported compression level"))
                } else {
                    Result.Ok({ bare -> Storer(bare) })
                }
            }
            CompressionMethod.Deflated -> {
                val default =
                    if (false) {
                        24
                    } else {
                        Compression.default().level().toLong()
                    }
                val level = (when (val tryResult = run { val optRecv0 = clampOpt((compressionLevel ?: default), deflateCompressionLevelRange()); val optErr0 = UnsupportedArchive("Unsupported compression level"); if (optRecv0 != null) Result.Ok(optRecv0) else Result.Err(optErr0) }) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }).toUInt()
                run {
                    val bestNonZopfli = Compression.best().level()
                    if (level > bestNonZopfli) {
                        val options = ZipResult.default().copy(iterationCount = NonZeroU64.tryFrom((level - bestNonZopfli).toULong()).unwrap())
                        return Result.Ok({ bare -> when (zopfliBufferSize) {
                            null -> GenericZipWriter.ZopfliDeflater(io.github.kotlinmania.zopfli.DeflateEncoder.new(options, Default.default(), bare))
                            else -> {
                                val size = zopfliBufferSize
                                GenericZipWriter.BufferedZopfliDeflater(BufWriter.withCapacity(size, io.github.kotlinmania.zopfli.DeflateEncoder.new(options, Default.default(), bare)))
                            }
                        } })
                    }
                }
                Result.Ok({ bare ->
                    GenericZipWriter.Deflater(DeflateEncoder.new(bare, Compression.new(level)))
                })
            }
            CompressionMethod.Deflate64 -> {
                Result.Err(UnsupportedArchive("Compressing Deflate64 is not supported"))
            }
            CompressionMethod.Bzip2 -> {
                val level1 = (when (val tryResult = run { val optRecv2 = clampOpt(run { val optRecv1 = compressionLevel; val optDefault1 = io.github.kotlinmania.bzip2.Compression.default().level().toLong(); optRecv1 ?: optDefault1 }, bzip2CompressionLevelRange()); val optErr2 = UnsupportedArchive("Unsupported compression level"); if (optRecv2 != null) Result.Ok(optRecv2) else Result.Err(optErr2) }) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }).toUInt()
                Result.Ok({ bare ->
                    GenericZipWriter.Bzip2(BzEncoder.new(bare, io.github.kotlinmania.bzip2.Compression.new(level1)))
                })
            }
            CompressionMethod.Aes -> Result.Err(UnsupportedArchive("AES encryption is enabled through FileOptions::with_aes_encryption"))
            CompressionMethod.Zstd -> {
                val level2 = when (val tryResult = run { val optRecv4 = clampOpt(run { val optRecv3 = compressionLevel; val optDefault3 = DEFAULT_COMPRESSION_LEVEL.toLong(); optRecv3 ?: optDefault3 }, compressionLevelRange()); val optErr4 = UnsupportedArchive("Unsupported compression level"); if (optRecv4 != null) Result.Ok(optRecv4) else Result.Err(optErr4) }) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                Result.Ok({ bare ->
                    GenericZipWriter.Zstd(ZstdEncoder.new(bare, level2.toInt()).unwrap())
                })
            }
            CompressionMethod.Xz -> {
                val level3 = (when (val tryResult = run { val optRecv5 = clampOpt((compressionLevel ?: 6L), RangeInclusive(0, 9, false)); val optErr5 = UnsupportedArchive("Unsupported compression level"); if (optRecv5 != null) Result.Ok(optRecv5) else Result.Err(optErr5) }) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }).toUInt()
                Result.Ok({ bare ->
                    GenericZipWriter.Xz(XzEncoder.new(bare, level3))
                })
            }
            is CompressionMethod.Unsupported -> {
                Result.Err(UnsupportedArchive("Unsupported compression"))
            }
        }
    }

    public open fun switchTo(makeNewSelf: SwitchWriterFunction<W>): ZipResult<Unit> {
        var selfMut = this
        val bare =
            when (val matchVal = replace(selfMut, Closed())) {
                is io.github.kotlinmania.zip.Storer -> {
                    val (w) = matchVal
                    w
                }
                is GenericZipWriter.Deflater -> {
                    val (w1) = matchVal
                    when (val tryResult = w1.finish()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                }
                is GenericZipWriter.ZopfliDeflater -> {
                    val (w2) = matchVal
                    when (val tryResult = w2.finish()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                }
                is GenericZipWriter.BufferedZopfliDeflater -> {
                    val (w3) = matchVal
                    when (val tryResult = when (val tryResult = w3.intoInner().mapErr({ e -> ZipError.Io(e.intoError()) })) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }.finish()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                }
                is GenericZipWriter.Bzip2 -> {
                    val (w4) = matchVal
                    when (val tryResult = w4.finish()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                }
                is GenericZipWriter.Zstd -> {
                    val (w5) = matchVal
                    when (val tryResult = w5.finish()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                }
                is GenericZipWriter.Xz -> {
                    val (w6) = matchVal
                    when (val tryResult = w6.finish()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                }
                is Closed -> {
                    return Result.Err(io.github.kotlinmania.rustlang.core.io.error.Error.new(ErrorKind.BrokenPipe, "ZipWriter was already closed").into())
                }
            }
        selfMut = makeNewSelf(bare)
        return Result.Ok(Unit)
    }

    public open fun refMut(): Write<*>? =
        when (this) {
            is io.github.kotlinmania.zip.Storer -> {
                val (w) = this
                ((w as Any?) as Write<*>)
            }
            is GenericZipWriter.Deflater -> {
                val (w1) = this
                ((w1 as Any?) as Write<*>)
            }
            is GenericZipWriter.ZopfliDeflater -> {
                val (w2) = this
                ((w2 as Any?) as Write<*>)
            }
            is GenericZipWriter.BufferedZopfliDeflater -> {
                val (w3) = this
                ((w3 as Any?) as Write<*>)
            }
            is GenericZipWriter.Bzip2 -> {
                val (w4) = this
                ((w4 as Any?) as Write<*>)
            }
            is GenericZipWriter.Zstd -> {
                val (w5) = this
                ((w5 as Any?) as Write<*>)
            }
            is GenericZipWriter.Xz -> {
                val (w6) = this
                ((w6 as Any?) as Write<*>)
            }
            is Closed -> null
        }

    public open fun isClosed(): Boolean =
        when (this) {
            is Closed -> true
            else -> false
        }

    public open fun getPlain(): W =
        when {
            this is io.github.kotlinmania.zip.Storer && (this as io.github.kotlinmania.zip.Storer<W>).value is MaybeEncrypted.Unencrypted -> {
                val (w) = this.value as MaybeEncrypted.Unencrypted<W>
                w
            }
            else -> error("Should have switched to stored and unencrypted beforehand")
        }

    public open fun unwrap(): W =
        when {
            this is io.github.kotlinmania.zip.Storer && (this as io.github.kotlinmania.zip.Storer<W>).value is MaybeEncrypted.Unencrypted -> {
                val (w) = this.value as MaybeEncrypted.Unencrypted<W>
                w
            }
            else -> error("Should have switched to stored and unencrypted beforehand")
        }
}

/**
 * ZIP archive generator
 *
 * Handles the bookkeeping involved in building an archive, and provides an
 * API to edit its contents.
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.core.result.Result
 * import io.github.kotlinmania.rustlang.std.io.Cursor
 * import io.github.kotlinmania.rustlang.std.io.Write
 * import zip.CompressionMethod
 * import zip.write.SimpleFileOptions
 *
 * // We use a buffer here, though you'd normally use a `File`
 * val buf = MutableList(65536) { 0 }
 * var zip = ZipWriter.new(Cursor.new(buf))
 * val options = SimpleFileOptions.default().compressionMethod(CompressionMethod.Stored)
 * when (val tryResult = zip.startFile("helloWorld.txt", options)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
 * when (val tryResult = zip.write("Hello, World!".encodeToByteArray())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
 * // Apply the changes you've made.
 * // Dropping the `ZipWriter` will have the same effect, but may silently fail
 * when (val tryResult = zip.finish()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
 * return Result.Ok(Unit)
 * ```
 */
public open class ZipWriter<W> internal constructor(
    innerCtorArg: GenericZipWriter<W>,
    filesCtorArg: IndexMap<String, ZipFileData>,
    public var stats: ZipWriterStats,
    public var writingToFile: Boolean,
    public var writingRaw: Boolean,
    @get:kotlin.jvm.JvmName("commentField") @set:kotlin.jvm.JvmName("assignCommentField") public var comment: List<UByte>,
    @get:kotlin.jvm.JvmName("zip64CommentField") @set:kotlin.jvm.JvmName("assignZip64CommentField") public var zip64Comment: List<UByte>?,
    @set:kotlin.jvm.JvmName("assignFlushOnFinishFileField") public var flushOnFinishFile: Boolean,
) where W : Write<W>, W : Seek {
    public var inner: GenericZipWriter<W> = innerCtorArg
        internal set

    public var files: IndexMap<String, ZipFileData> = filesCtorArg
        internal set

    public open fun fmt(f: StringBuilder): Result<Unit, Error> = run { f.append("ZipWriter {files: ${this.files}, stats: ${this.stats}, writing_to_file: ${this.writingToFile}, writing_raw: ${this.writingRaw}, comment: ${this.comment}, flush_on_finish_file: ${this.flushOnFinishFile}}"); Result.Ok<Unit, Error>(Unit) }

    public companion object {
        public operator fun <W> invoke(
            inner: GenericZipWriter<W>,
            files: IndexMap<String, ZipFileData>,
            stats: ZipWriterStats,
            writingToFile: Boolean,
            writingRaw: Boolean,
            comment: List<UByte>,
            zip64Comment: List<UByte>?,
            flushOnFinishFile: Boolean,
        ): ZipWriter<W> where W : Write<W>, W : Seek = ZipWriter<W>(
            innerCtorArg = inner,
            filesCtorArg = files,
            stats = stats,
            writingToFile = writingToFile,
            writingRaw = writingRaw,
            comment = comment,
            zip64Comment = zip64Comment,
            flushOnFinishFile = flushOnFinishFile,
        )
    }
}

public open class ZipWriterStats(
    public var hasher: Hasher,
    public var start: ULong,
    public var bytesWritten: ULong,
) {
    override fun toString(): String = "ZipWriterStats(hasher=$hasher, start=$start, bytesWritten=$bytesWritten)"

    public open fun update(buf: List<UByte>) {
        this.hasher.update(buf)
        this.bytesWritten += buf.size.toULong()
    }

    public companion object {
        public fun default(): ZipWriterStats = ZipWriterStats(null as Hasher, 0uL, 0uL)
    }
}

internal interface Sealed

/**
 * File options Extensions
 */
public interface FileOptionExtension : Sealed {
    /**
     * Extra Data
     */
    public fun extraData(): Vec<UByte, Global>?

    /**
     * Central Extra Data
     */
    public fun centralExtraData(): Vec<UByte, Global>?
}

public fun Unit.extraData(): Vec<UByte, Global>? = null

public fun Unit.centralExtraData(): Vec<UByte, Global>? = null

public fun ExtendedFileOptions.extraData(): Vec<UByte, Global>? = this.extraData

public fun ExtendedFileOptions.centralExtraData(): Vec<UByte, Global>? = this.centralExtraData

public sealed class EncryptWith : Arbitrary {
    public class ZipCrypto internal constructor(public var field0: ZipCryptoKeys, field1CtorArg: PhantomData<Unit>) : EncryptWith() {
        public var field1: PhantomData<Unit> = field1CtorArg
            internal set

        public operator fun component1(): ZipCryptoKeys = this.field0

        public operator fun component2(): PhantomData<Unit> = this.field1

        public fun copy(field0: ZipCryptoKeys = this.field0, field1: PhantomData<Unit> = this.field1): ZipCrypto = ZipCrypto(field0 = field0, field1CtorArg = field1)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ZipCrypto) return false
            if (this.field0 != other.field0) return false
            if (this.field1 != other.field1) return false
            return true
        }

        override fun hashCode(): Int {
            var result = this.field0.hashCode()
            result = 31 * result + this.field1.hashCode()
            return result
        }

        public companion object {
            public operator fun invoke(
                field0: ZipCryptoKeys,
                field1: PhantomData<Unit>,
            ): ZipCrypto = ZipCrypto(
                field0 = field0,
                field1CtorArg = field1,
            )
        }
    }

    public fun rustEquals(other: EncryptWith): Boolean = this == other

    public companion object {
        public fun arbitrary(u: Unstructured): io.github.kotlinmania.arbitrary.Result<EncryptWith> {
            return Result.Ok<EncryptWith, Error>(EncryptWith.ZipCrypto(when (val tryResult = ZipCryptoKeys.arbitrary(u)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<EncryptWith, Error>(tryResult.errValue()) }, PhantomData()))
        }
    }
}

/**
 * Metadata for a file to be written
 */
public open class FileOptions<T : FileOptionExtension>(
    internal var compressionMethod: CompressionMethod,
    internal var compressionLevel: Long?,
    internal var lastModifiedTime: DateTime,
    public var permissions: UInt?,
    internal var largeFile: Boolean,
    public var encryptWith: EncryptWith?,
    public var extendedOptions: T,
    public var alignment: UShort,
    public var zopfliBufferSize: Int?,
) {
    public open fun clone(): FileOptions<T> = FileOptions(compressionMethod, compressionLevel, lastModifiedTime, permissions, largeFile, encryptWith, extendedOptions, alignment, zopfliBufferSize)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FileOptions<*>) return false
        if (this.compressionMethod != other.compressionMethod) return false
        if (this.compressionLevel != other.compressionLevel) return false
        if (this.lastModifiedTime != other.lastModifiedTime) return false
        if (this.permissions != other.permissions) return false
        if (this.largeFile != other.largeFile) return false
        if (this.encryptWith != other.encryptWith) return false
        if (this.extendedOptions != other.extendedOptions) return false
        if (this.alignment != other.alignment) return false
        if (this.zopfliBufferSize != other.zopfliBufferSize) return false
        return true
    }

    override fun hashCode(): Int {
        var result = this.compressionMethod.hashCode()
        result = 31 * result + (this.compressionLevel?.hashCode() ?: 0)
        result = 31 * result + this.lastModifiedTime.hashCode()
        result = 31 * result + (this.permissions?.hashCode() ?: 0)
        result = 31 * result + this.largeFile.hashCode()
        result = 31 * result + (this.encryptWith?.hashCode() ?: 0)
        result = 31 * result + this.extendedOptions.hashCode()
        result = 31 * result + this.alignment.hashCode()
        result = 31 * result + (this.zopfliBufferSize?.hashCode() ?: 0)
        return result
    }

    override fun toString(): String = "FileOptions(compressionMethod=$compressionMethod, compressionLevel=$compressionLevel, lastModifiedTime=$lastModifiedTime, permissions=$permissions, largeFile=$largeFile, encryptWith=$encryptWith, extendedOptions=$extendedOptions, alignment=$alignment, zopfliBufferSize=$zopfliBufferSize)"

    public open fun normalize(defaultTFn: () -> T) {
        if (!this.lastModifiedTime.isValid()) {
            this.lastModifiedTime = FileOptions.default<T>(defaultTFn).lastModifiedTime
        }
        (this.permissions ?: (420u).also { this.permissions = it }) = (this.permissions ?: (420u).also { this.permissions = it }) or S_IFREG
    }

    /**
     * Set the compression method for the new file
     *
     * The default is `CompressionMethod.Deflated` if it is enabled. If not,
     * `CompressionMethod.Bzip2` is the default if it is enabled. If neither `bzip2` nor `deflate`
     * is enabled, `CompressionMethod.Zlib` is the default. If all else fails,
     * `CompressionMethod.Stored` becomes the default and files are written uncompressed.
     */
    public open fun compressionMethod(method: CompressionMethod): FileOptions<T> {
        this.compressionMethod = method
        return this
    }

    /**
     * Set the compression level for the new file
     *
     * `None` value specifies default compression level.
     *
     * Range of values depends on compression method:
     * * `Deflated`: 10 - 264 for Zopfli, 0 - 9 for other encoders. Default is 24 if Zopfli is the
     *   only encoder, or 6 otherwise.
     * * `Bzip2`: 0 - 9. Default is 6
     * * `Zstd`: -7 - 22, with zero being mapped to default level. Default is 3
     * * others: only `None` is allowed
     */
    public open fun compressionLevel(level: Long?): FileOptions<T> {
        this.compressionLevel = level
        return this
    }

    /**
     * Set the last modified time
     *
     * The default is the current timestamp if the `time` feature is enabled, and 1980-01-01
     * otherwise
     */
    public open fun lastModifiedTime(modTime: DateTime): FileOptions<T> {
        this.lastModifiedTime = modTime
        return this
    }

    /**
     * Set the permissions for the new file.
     *
     * The format is represented with unix-style permissions.
     * The default is `0o644`, which represents `rw - r - - r - -` for files,
     * and `0o755`, which represents `rwxr - xr - x` for directories.
     *
     * This method only preserves the file permissions bits (via a `0o777`) and discards
     * higher file mode bits. So it cannot be used to denote an entry as a directory,
     * symlink, or other special file type.
     */
    public open fun unixPermissions(mode: UInt): FileOptions<T> {
        this.permissions = mode and 511u
        return this
    }

    /**
     * Set whether the new file's compressed and uncompressed size is less than 4 GiB.
     *
     * If set to `false` and the file exceeds the limit, an I/O error is thrown and the file is
     * aborted. If set to `true`, readers will require ZIP64 support and if the file does not
     * exceed the limit, 20 B are wasted. The default is `false`.
     */
    public open fun largeFile(large: Boolean): FileOptions<T> {
        this.largeFile = large
        return this
    }

    public open fun withDeprecatedEncryption(password: List<UByte>): FileOptions<T> = this.let { structBase6 -> FileOptions(compressionMethod = structBase6.compressionMethod, compressionLevel = structBase6.compressionLevel, lastModifiedTime = structBase6.lastModifiedTime, permissions = structBase6.permissions, largeFile = structBase6.largeFile, encryptWith = EncryptWith.ZipCrypto(ZipCryptoKeys.derive(password), PhantomData()), extendedOptions = structBase6.extendedOptions, alignment = structBase6.alignment, zopfliBufferSize = structBase6.zopfliBufferSize) }

    /**
     * Sets the size of the buffer used to hold the next block that Zopfli will compress. The
     * larger the buffer, the more effective the compression, but the more memory is required.
     * A value of `None` indicates no buffer, which is recommended only when all non-empty writes
     * are larger than about 32 KiB.
     */
    public open fun withZopfliBuffer(size: Int?): FileOptions<T> {
        this.zopfliBufferSize = size
        return this
    }

    /**
     * Returns the compression level currently set.
     */
    public open fun getCompressionLevel(): Long? = this.compressionLevel

    /**
     * Sets the alignment to the given number of bytes.
     */
    public open fun withAlignment(alignment: UShort): FileOptions<T> {
        this.alignment = alignment
        return this
    }

    public companion object {
        /**
         * Construct a new FileOptions object
         */
        public fun <T : FileOptionExtension> default(defaultTFn: () -> T): FileOptions<T> = FileOptions(compressionMethod = CompressionMethod.default(), compressionLevel = null, lastModifiedTime = DateTime.defaultForWrite(), permissions = null, largeFile = false, encryptWith = null, extendedOptions = defaultTFn(), alignment = 1u.toUShort(), zopfliBufferSize = 1 shl 15)
    }
}

/**
 * Simple File Options. Can be copied and good for simple writing zip files
 */
public typealias SimpleFileOptions = FileOptions<Unit>

/**
 * Adds Extra Data and Central Extra Data. It does not implement copy.
 */
public typealias FullFileOptions = FileOptions<ExtendedFileOptions>

/**
 * The Extension for Extra Data and Central Extra Data
 */
public open class ExtendedFileOptions(
    internal var extraData: Vec<UByte, Global>,
    internal var centralExtraData: Vec<UByte, Global>,
) {
    public open fun clone(): ExtendedFileOptions = ExtendedFileOptions(extraData, centralExtraData)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ExtendedFileOptions) return false
        if (this.extraData != other.extraData) return false
        if (this.centralExtraData != other.centralExtraData) return false
        return true
    }

    override fun hashCode(): Int {
        var result = this.extraData.hashCode()
        result = 31 * result + this.centralExtraData.hashCode()
        return result
    }

    /**
     * Adds an extra data field, unless we detect that it's invalid.
     */
    public open fun addExtraData(headerId: UShort, data: List<UByte>, centralOnly: Boolean): ZipResult<Unit> {
        val len = data.size + 4
        return if (this.extraData.len() + this.centralExtraData.len() + len > UShort.MAX_VALUE.toInt()) {
            Result.Err(InvalidArchive("Extra data field would be longer than allowed"))
        } else {
            var field =
                if (centralOnly) {
                    this.centralExtraData
                } else {
                    this.extraData
                }
            val vec = Arc.getMut(field)
            val vec1 =
                when (vec) {
                    null -> {
                        field = field.clone()
                        Arc.getMut(field).unwrap()
                    }
                    else -> {
                        val exclusive = vec
                        exclusive
                    }
                }
            when (val tryResult = ExtendedFileOptions.addExtraDataUnchecked(vec1, headerId, data)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            when (val tryResult = ExtendedFileOptions.validateExtraData(vec1, true)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
            Result.Ok(Unit)
        }
    }

    public open fun fmt(f: StringBuilder): Result<Unit, Error> = run { f.append("ExtendedFileOptions {extra_data: vec!${this.extraData}.into(), central_extra_data: vec!${this.centralExtraData}.into()}"); Result.Ok<Unit, Error>(Unit) }

    public companion object {
        public fun default(): ExtendedFileOptions = ExtendedFileOptions(Vec.new(), Vec.new())

        public fun addExtraDataUnchecked(vec: Vec<UByte, Global>, headerId: UShort, data: List<UByte>): Result<Unit, ZipError> {
            vec.reserveExact(data.size + 4)
            when (val tryResult = vec.writeU16Le(headerId)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, ZipError>(tryResult.errValue()) }
            when (val tryResult = vec.writeU16Le(data.size.toUShort())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, ZipError>(tryResult.errValue()) }
            when (val tryResult = vec.writeAll(data)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, ZipError>(tryResult.errValue()) }
            return Result.Ok<Unit, ZipError>(Unit)
        }

        public fun validateExtraData(data: List<UByte>, disallowZip64: Boolean): ZipResult<Unit> {
            val len = data.size.toULong()
            if (len == 0uL) {
                return Result.Ok(Unit)
            }
            if (len > UShort.MAX_VALUE.toULong()) {
                return Result.Err(ZipError.Io(io.github.kotlinmania.rustlang.core.io.error.Error.new(ErrorKind.Other, "Extra-data field can't exceed u16::MAX bytes")))
            }
            val data1 = Cursor.new(data)
            var pos = data1.position()
            while (pos < len) {
                if (len - data1.position() < 4uL) {
                    return Result.Err(ZipError.Io(io.github.kotlinmania.rustlang.core.io.error.Error.new(ErrorKind.Other, "Extra-data field doesn't have room for ID and length")))
                }
                run {
                    val headerId = when (val tryResult = data1.readU16Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                    if (EXTRA_FIELD_MAPPING.contains(headerId)) {
                        return Result.Err(ZipError.Io(io.github.kotlinmania.rustlang.core.io.error.Error.new(ErrorKind.Other, RustAllocString.from("Extra data header ID $headerId requires crate feature \"unreserved\""))))
                    }
                    when (val tryResult = data1.seek(SeekFrom.Current(-2L))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                }
                when (val tryResult = parseSingleExtraField(ZipFileData.default(), data1, pos, disallowZip64)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
                pos = data1.position()
            }
            return Result.Ok(Unit)
        }
    }
}

public fun arbitraryFileOptionsExtendedFileOptions(u: Unstructured): io.github.kotlinmania.arbitrary.Result<FileOptions<ExtendedFileOptions>> {
    var options =
        io.github.kotlinmania.arbitrary.Result.default().copy(compressionMethod = when (val tryResult = CompressionMethod.arbitrary(u)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<FileOptions<ExtendedFileOptions>, Error>(tryResult.errValue()) }, compressionLevel = if (when (val tryResult = Boolean.arbitrary(u)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<FileOptions<ExtendedFileOptions>, Error>(tryResult.errValue()) }) {
            when (val tryResult = u.intInRange(0..24)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<FileOptions<ExtendedFileOptions>, Error>(tryResult.errValue()) }
        } else {
            null
        }, lastModifiedTime = when (val tryResult = DateTime.arbitrary(u)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<FileOptions<ExtendedFileOptions>, Error>(tryResult.errValue()) }, permissions = when (val tryResult = Option.arbitrary(u)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<FileOptions<ExtendedFileOptions>, Error>(tryResult.errValue()) }, largeFile = when (val tryResult = Boolean.arbitrary(u)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<FileOptions<ExtendedFileOptions>, Error>(tryResult.errValue()) }, encryptWith = when (val tryResult = Option.arbitrary(u)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<FileOptions<ExtendedFileOptions>, Error>(tryResult.errValue()) }, alignment = when (val tryResult = UShort.arbitrary(u)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<FileOptions<ExtendedFileOptions>, Error>(tryResult.errValue()) }, zopfliBufferSize = null)
    if (options.compressionMethod == CompressionMethod.Deflated && when (val tryResult = Boolean.arbitrary(u)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<FileOptions<ExtendedFileOptions>, Error>(tryResult.errValue()) }) {
        options.zopfliBufferSize = if (when (val tryResult = Boolean.arbitrary(u)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<FileOptions<ExtendedFileOptions>, Error>(tryResult.errValue()) }) {
            2
        } else {
            3
        } shl (when (val tryResult = u.intInRange(8..20)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<FileOptions<ExtendedFileOptions>, Error>(tryResult.errValue()) }).toInt()
    }
    when (val tryResult = u.arbitraryLoop(0, 10, closure7@{ u1 ->
        when (val tryResult = options.addExtraData(when (val tryResult = u1.intInRange(2u.toUShort()..UShort.MAX_VALUE)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return@closure7 Result.Err(tryResult.errValue()) }, when (val tryResult = Box.arbitrary(u1)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return@closure7 Result.Err(tryResult.errValue()) }, when (val tryResult = Boolean.arbitrary(u1)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return@closure7 Result.Err(tryResult.errValue()) }).mapErr({ io.github.kotlinmania.arbitrary.Error.IncorrectFormat })) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return@closure7 Result.Err(tryResult.errValue()) }
        Result.Ok(ControlFlow.Continue(Unit))
    })) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<FileOptions<ExtendedFileOptions>, Error>(tryResult.errValue()) }
    when (val tryResult = ZipWriter.new(Cursor.new(Vec.new())).startFile("", options.clone()).mapErr({ io.github.kotlinmania.arbitrary.Error.IncorrectFormat })) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<FileOptions<ExtendedFileOptions>, Error>(tryResult.errValue()) }
    return Result.Ok<FileOptions<ExtendedFileOptions>, Error>(options)
}

/**
 * Adds an extra data field.
 */
public fun FileOptions<ExtendedFileOptions>.addExtraData(headerId: UShort, data: List<UByte>, centralOnly: Boolean): ZipResult<Unit> = this.extendedOptions.addExtraData(headerId, data, centralOnly)

/**
 * Removes the extra data fields.
 */
public fun FileOptions<ExtendedFileOptions>.clearExtraData(): FileOptions<ExtendedFileOptions> {
    if (!this.extendedOptions.extraData.isEmpty()) {
        this.extendedOptions.extraData = Vec.new<UByte>()
    }
    if (!this.extendedOptions.centralExtraData.isEmpty()) {
        this.extendedOptions.centralExtraData = Vec.new<UByte>()
    }
    return this
}

public typealias SwitchWriterFunction<W> = (MaybeEncrypted<W>) -> GenericZipWriter<W>

internal fun deflateCompressionLevelRange(): RangeInclusive<Long> {
    val min =
        if (false) {
            Compression.fast().level().toLong()
        } else {
            Compression.best().level().toLong() + 1L
        }
    val max =
        Compression.best().level().toLong() +
            if (false) {
                UByte.MAX_VALUE.toLong()
            } else {
                0L
            }
    return RangeInclusive(min, max, false)
}

internal fun bzip2CompressionLevelRange(): RangeInclusive<Long> {
    val min = io.github.kotlinmania.bzip2.Compression.fast().level().toLong()
    val max = io.github.kotlinmania.bzip2.Compression.best().level().toLong()
    return RangeInclusive(min, max, false)
}

internal fun <T, U> clampOpt(value: T, range: RangeInclusive<U>): T? {
    return if (range.contains((value.tryInto().ok() ?: return null))) {
        value
    } else {
        null
    }
}

internal fun <W> updateAesExtraData(writer: W, file: ZipFileData): ZipResult<Unit> where W : Write<W>, W : Seek {
    val (aesMode, version, compressionMethod) = file.aesMode ?: return Result.Ok(Unit)
    val extraDataStart = file.extraDataStart!!
    when (val tryResult = writer.seek(SeekFrom.Start(extraDataStart + file.aesExtraDataStart))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    val buf = Vec.new()
    // Note: implement this using the Block trait!
    // Extra field header ID.
    when (val tryResult = buf.writeU16Le(0x9901)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    // Data size.
    when (val tryResult = buf.writeU16Le(7)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    // Integer version number.
    when (val tryResult = buf.writeU16Le(version.toUShort())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    // Vendor ID.
    when (val tryResult = buf.writeAll("AE".encodeToByteArray().map { it.toUByte() })) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    // AES encryption strength.
    when (val tryResult = buf.writeAll(listOf(aesMode.toUByte()))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    // Real compression method.
    when (val tryResult = buf.writeU16Le(compressionMethod.serializeToU16())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    when (val tryResult = writer.writeAll(buf)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    val aesExtraDataStart = file.aesExtraDataStart.toInt()
    val extraField = Arc.getMut(file.extraField!!).unwrap()
    run { val dstTmp8 = extraField; val srcTmp8 = buf; for (idxTmp8 in srcTmp8.indices) dstTmp8[(aesExtraDataStart) + idxTmp8] = srcTmp8[idxTmp8] }
    return Result.Ok(Unit)
}

internal fun <T> updateLocalFileHeader(writer: T, file: ZipFileData): ZipResult<Unit> where T : Write<T>, T : Seek {
    val CRC32_OFFSET: ULong = 14uL
    when (val tryResult = writer.seek(SeekFrom.Start(file.headerStart + CRC32_OFFSET))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    when (val tryResult = writer.writeU32Le(file.crc32)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    if (file.largeFile) {
        when (val tryResult = writer.writeU32Le(ZIP64_BYTES_THR.toUInt())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
        when (val tryResult = writer.writeU32Le(ZIP64_BYTES_THR.toUInt())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
        when (val tryResult = updateLocalZip64ExtraField(writer, file)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        file.compressedSize = ZIP64_BYTES_THR
        file.uncompressedSize = ZIP64_BYTES_THR
    } else {
        // check compressed size as well as it can also be slightly larger than uncompressed size
        if (file.compressedSize > ZIP64_BYTES_THR) {
            return Result.Err(ZipError.Io(io.github.kotlinmania.rustlang.core.io.error.Error.new(ErrorKind.Other, "Large file option has not been set")))
        }
        when (val tryResult = writer.writeU32Le(file.compressedSize.toUInt())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
        // uncompressed size is already checked on write to catch it as soon as possible
        when (val tryResult = writer.writeU32Le(file.uncompressedSize.toUInt())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    }
    return Result.Ok(Unit)
}

internal fun <T : Write<T>> writeCentralDirectoryHeader(writer: T, file: ZipFileData): ZipResult<Unit> {
    val block = when (val tryResult = file.block()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
    when (val tryResult = block.write(writer)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    // file name
    when (val tryResult = writer.writeAll(file.fileNameRaw)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    // extra field
    when (val matchVal = file.extraField) {
        null -> {}
        else -> {
            val extraField = matchVal
            when (val tryResult = writer.writeAll(extraField)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
        }
    }
    when (val matchVal1 = file.centralExtraField) {
        null -> {}
        else -> {
            val centralExtraField = matchVal1
            when (val tryResult = writer.writeAll(centralExtraField)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
        }
    }
    // file comment
    when (val tryResult = writer.writeAll(file.fileComment.encodeToByteArray().map { it.toUByte() })) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    return Result.Ok(Unit)
}

internal fun <T> updateLocalZip64ExtraField(writer: T, file: ZipFileData): ZipResult<Unit> where T : Write<T>, T : Seek {
    val block = when (val tryResult = run { val optRecv9 = file.zip64ExtraFieldBlock(); val optErr9 = InvalidArchive("Attempted to update a nonexistent ZIP64 extra field"); if (optRecv9 != null) Result.Ok(optRecv9) else Result.Err(optErr9) }) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    val zip64ExtraFieldStart = file.headerStart + sizeOf<ZipLocalEntryBlock>(typeLayoutT = UnresolvedTypeLayout<ZipLocalEntryBlock>()).toULong() + file.fileNameRaw.size.toULong()
    when (val tryResult = writer.seek(SeekFrom.Start(zip64ExtraFieldStart))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    val block1 = block.serialize()
    when (val tryResult = writer.writeAll(block1.deref())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    val extraField = Arc.getMut(file.extraField!!).unwrap()
    run { val dstTmp10 = extraField; val srcTmp10 = block1; for (idxTmp10 in srcTmp10.indices) dstTmp10[idxTmp10] = srcTmp10[idxTmp10] }
    return Result.Ok(Unit)
}

public val EXTRA_FIELD_MAPPING: UShortArray = ushortArrayOf(0x0007u.toUShort(), 0x0008u.toUShort(), 0x0009u.toUShort(), 0x000au.toUShort(), 0x000cu.toUShort(), 0x000du.toUShort(), 0x000eu.toUShort(), 0x000fu.toUShort(), 0x0014u.toUShort(), 0x0015u.toUShort(), 0x0016u.toUShort(), 0x0017u.toUShort(), 0x0018u.toUShort(), 0x0019u.toUShort(), 0x0020u.toUShort(), 0x0021u.toUShort(), 0x0022u.toUShort(), 0x0023u.toUShort(), 0x0065u.toUShort(), 0x0066u.toUShort(), 0x4690u.toUShort(), 0x07c8u.toUShort(), 0x2605u.toUShort(), 0x2705u.toUShort(), 0x2805u.toUShort(), 0x334du.toUShort(), 0x4341u.toUShort(), 0x4453u.toUShort(), 0x4704u.toUShort(), 0x470fu.toUShort(), 0x4b46u.toUShort(), 0x4c41u.toUShort(), 0x4d49u.toUShort(), 0x4f4cu.toUShort(), 0x5356u.toUShort(), 0x554eu.toUShort(), 0x5855u.toUShort(), 0x6542u.toUShort(), 0x756eu.toUShort(), 0x7855u.toUShort(), 0xa220u.toUShort(), 0xfd4au.toUShort(), 0x9902u.toUShort())
