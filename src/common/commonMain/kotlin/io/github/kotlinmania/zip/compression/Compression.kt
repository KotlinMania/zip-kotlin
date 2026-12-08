// port-lint: source compression.rs
package io.github.kotlinmania.zip.compression

import io.github.kotlinmania.bzip2.bufread.BzDecoder
import io.github.kotlinmania.deflate64.Deflate64Decoder
import io.github.kotlinmania.flate2.deflate.bufread.DeflateDecoder
import io.github.kotlinmania.rustlang.alloc.io.bufread.BufRead
import io.github.kotlinmania.rustlang.alloc.io.read.Read
import io.github.kotlinmania.rustlang.core.fmt.Error
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.xz2.bufread.XzDecoder
import io.github.kotlinmania.zip.result.ZipError
import io.github.kotlinmania.zip.result.ZipResult
import io.github.kotlinmania.zip.zipcrypto.finish
import io.github.kotlinmania.zip.zipcrypto.intoInner
import io.github.kotlinmania.zstd.stream.raw.Decoder

// Possible ZIP compression methods.

/**
 * Identifies the storage format used to compress a file within a ZIP archive.
 *
 * Each file's compression method is stored alongside it, allowing the
 * contents to be read without context.
 *
 * When creating ZIP files, you may choose the method to use with
 * [write.FileOptions.compressionMethod]
 */
public sealed class CompressionMethod {
    /**
     * Store the file as is
     */
    public data object Stored : CompressionMethod()
    /**
     * Compress the file using Deflate
     */
    public data object Deflated : CompressionMethod()
    /**
     * Compress the file using Deflate64.
     * Decoding deflate64 is supported but encoding deflate64 is not supported.
     */
    public data object Deflate64 : CompressionMethod()
    /**
     * Compress the file using BZIP2
     */
    public data object Bzip2 : CompressionMethod()
    /**
     * Compress the file using ZStandard
     */
    public data object Zstd : CompressionMethod()
    /**
     * Compress the file using XZ
     */
    public data object Xz : CompressionMethod()
    /**
     * Unsupported compression method
     */
    public data class Unsupported(public var value: UShort) : CompressionMethod()

    public fun rustEquals(other: CompressionMethod): Boolean = this == other

    public open fun serializeToU16(): UShort =
        when (this) {
            CompressionMethod.Stored -> 0u.toUShort()
            CompressionMethod.Deflated -> 8u.toUShort()
            CompressionMethod.Deflate64 -> 9u.toUShort()
            CompressionMethod.Bzip2 -> 12u.toUShort()
            CompressionMethod.Zstd -> 93u.toUShort()
            CompressionMethod.Xz -> 95u.toUShort()
            is CompressionMethod.Unsupported -> {
                val (v) = this
                v
            }
        }

    /**
     * Converts a CompressionMethod to a u16
     */
    public open fun toU16(): UShort = this.serializeToU16()

    public open fun fmt(f: StringBuilder): Result<Unit, Error> {
        // Just duplicate what the Debug format looks like, i.e, the enum key:
        return run { f.append("${this}"); Result.Ok<Unit, Error>(Unit) }
    }

    public companion object {
        /**
         * All compression methods defined for the ZIP format
         */
        public val STORE: CompressionMethod = CompressionMethod.Stored

        public val SHRINK: CompressionMethod = CompressionMethod.Unsupported(1u.toUShort())

        public val REDUCE_1: CompressionMethod = CompressionMethod.Unsupported(2u.toUShort())

        public val REDUCE_2: CompressionMethod = CompressionMethod.Unsupported(3u.toUShort())

        public val REDUCE_3: CompressionMethod = CompressionMethod.Unsupported(4u.toUShort())

        public val REDUCE_4: CompressionMethod = CompressionMethod.Unsupported(5u.toUShort())

        public val IMPLODE: CompressionMethod = CompressionMethod.Unsupported(6u.toUShort())

        public val DEFLATE: CompressionMethod = CompressionMethod.Deflated

        public val DEFLATE1: CompressionMethod = CompressionMethod.Unsupported(8u.toUShort())

        public val DEFLATE64: CompressionMethod = CompressionMethod.Deflate64

        public val DEFLATE641: CompressionMethod = CompressionMethod.Unsupported(9u.toUShort())

        public val PKWARE_IMPLODE: CompressionMethod = CompressionMethod.Unsupported(10u.toUShort())

        public val BZIP2: CompressionMethod = CompressionMethod.Bzip2

        public val BZIP21: CompressionMethod = CompressionMethod.Unsupported(12u.toUShort())

        public val LZMA: CompressionMethod = CompressionMethod.Unsupported(14u.toUShort())

        public val IBM_ZOS_CMPSC: CompressionMethod = CompressionMethod.Unsupported(16u.toUShort())

        public val IBM_TERSE: CompressionMethod = CompressionMethod.Unsupported(18u.toUShort())

        public val ZSTD_DEPRECATED: CompressionMethod = CompressionMethod.Unsupported(20u.toUShort())

        public val ZSTD: CompressionMethod = CompressionMethod.Zstd

        public val ZSTD1: CompressionMethod = CompressionMethod.Unsupported(93u.toUShort())

        public val MP3: CompressionMethod = CompressionMethod.Unsupported(94u.toUShort())

        public val XZ: CompressionMethod = CompressionMethod.Xz

        public val XZ1: CompressionMethod = CompressionMethod.Unsupported(95u.toUShort())

        public val JPEG: CompressionMethod = CompressionMethod.Unsupported(96u.toUShort())

        public val WAVPACK: CompressionMethod = CompressionMethod.Unsupported(97u.toUShort())

        public val PPMD: CompressionMethod = CompressionMethod.Unsupported(98u.toUShort())

        public val AES: CompressionMethod = CompressionMethod.Unsupported(99u.toUShort())

        public fun parseFromU16(value: UShort): CompressionMethod =
            when (value) {
                0u.toUShort() -> CompressionMethod.Stored
                8u.toUShort() -> CompressionMethod.Deflated
                9u.toUShort() -> CompressionMethod.Deflate64
                12u.toUShort() -> CompressionMethod.Bzip2
                95u.toUShort() -> CompressionMethod.Xz
                93u.toUShort() -> CompressionMethod.Zstd
                else -> {
                    val v = value
                    CompressionMethod.Unsupported(v)
                }
            }

        /**
         * Converts a u16 to its corresponding CompressionMethod
         */
        public fun fromU16(value: UShort): CompressionMethod = CompressionMethod.parseFromU16(value)

        public fun default(): CompressionMethod = CompressionMethod.Deflated
    }
}

/**
 * The compression methods which have been implemented.
 */
public val SUPPORTED_COMPRESSION_METHODS: List<CompressionMethod> = listOf(CompressionMethod.Stored, CompressionMethod.Deflated, CompressionMethod.Deflate64, CompressionMethod.Bzip2, CompressionMethod.Zstd, CompressionMethod.Xz)

public sealed class Decompressor<R : BufRead> : Read<Decompressor<R>> {
    public data class Stored<R : BufRead>(public var value: R) : Decompressor<R>()
    public class Deflated<R : BufRead> internal constructor(valueCtorArg: DeflateDecoder<R>) : Decompressor<R>() {
        public var value: DeflateDecoder<R> = valueCtorArg
            internal set

        public operator fun component1(): DeflateDecoder<R> = this.value

        public fun copy(value: DeflateDecoder<R> = this.value): Deflated<R> = Deflated<R>(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Deflated<*>) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun <R : BufRead> invoke(
                value: DeflateDecoder<R>,
            ): Deflated<R> = Deflated<R>(
                valueCtorArg = value,
            )
        }
    }
    public class Deflate64<R : BufRead> internal constructor(valueCtorArg: Deflate64Decoder<R>) : Decompressor<R>() {
        public var value: Deflate64Decoder<R> = valueCtorArg
            internal set

        public operator fun component1(): Deflate64Decoder<R> = this.value

        public fun copy(value: Deflate64Decoder<R> = this.value): Deflate64<R> = Deflate64<R>(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Deflate64<*>) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun <R : BufRead> invoke(
                value: Deflate64Decoder<R>,
            ): Deflate64<R> = Deflate64<R>(
                valueCtorArg = value,
            )
        }
    }
    public class Bzip2<R : BufRead> internal constructor(valueCtorArg: BzDecoder<R>) : Decompressor<R>() {
        public var value: BzDecoder<R> = valueCtorArg
            internal set

        public operator fun component1(): BzDecoder<R> = this.value

        public fun copy(value: BzDecoder<R> = this.value): Bzip2<R> = Bzip2<R>(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Bzip2<*>) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun <R : BufRead> invoke(
                value: BzDecoder<R>,
            ): Bzip2<R> = Bzip2<R>(
                valueCtorArg = value,
            )
        }
    }
    public class Zstd<R : BufRead> internal constructor(valueCtorArg: Decoder<R>) : Decompressor<R>() {
        public var value: Decoder<R> = valueCtorArg
            internal set

        public operator fun component1(): Decoder<R> = this.value

        public fun copy(value: Decoder<R> = this.value): Zstd<R> = Zstd<R>(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Zstd<*>) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun <R : BufRead> invoke(
                value: Decoder<R>,
            ): Zstd<R> = Zstd<R>(
                valueCtorArg = value,
            )
        }
    }
    public class Xz<R : BufRead> internal constructor(valueCtorArg: XzDecoder<R>) : Decompressor<R>() {
        public var value: XzDecoder<R> = valueCtorArg
            internal set

        public operator fun component1(): XzDecoder<R> = this.value

        public fun copy(value: XzDecoder<R> = this.value): Xz<R> = Xz<R>(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Xz<*>) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun <R : BufRead> invoke(
                value: XzDecoder<R>,
            ): Xz<R> = Xz<R>(
                valueCtorArg = value,
            )
        }
    }

    public override fun read(buf: MutableList<UByte>): Result<Int, io.github.kotlinmania.rustlang.core.io.error.Error> =
        when (this) {
            is Decompressor.Stored -> {
                val (r) = this
                r.read(buf)
            }
            is Decompressor.Deflated -> {
                val (r1) = this
                r1.read(buf)
            }
            is Decompressor.Deflate64 -> {
                val (r2) = this
                r2.read(buf)
            }
            is Decompressor.Bzip2 -> {
                val (r3) = this
                r3.read(buf)
            }
            is Decompressor.Zstd -> {
                val (r4) = this
                r4.read(buf)
            }
            is Decompressor.Xz -> {
                val (r5) = this
                r5.read(buf)
            }
        }

    /**
     * Consumes this decoder, returning the underlying reader.
     */
    public open fun intoInner(): R =
        when (this) {
            is Decompressor.Stored -> {
                val (r) = this
                r
            }
            is Decompressor.Deflated -> {
                val (r1) = this
                r1.intoInner()
            }
            is Decompressor.Deflate64 -> {
                val (r2) = this
                r2.intoInner()
            }
            is Decompressor.Bzip2 -> {
                val (r3) = this
                r3.intoInner()
            }
            is Decompressor.Zstd -> {
                val (r4) = this
                r4.finish()
            }
            is Decompressor.Xz -> {
                val (r5) = this
                r5.intoInner()
            }
        }

    public companion object {
        public fun <R : BufRead> new(reader: R, compressionMethod: CompressionMethod): ZipResult<Decompressor<R>> {
            return Result.Ok(when (compressionMethod) {
                CompressionMethod.Stored -> Decompressor.Stored(reader)
                CompressionMethod.Deflated -> {
                    Decompressor.Deflated(DeflateDecoder.new(reader))
                }
                CompressionMethod.Deflate64 -> {
                    Decompressor.Deflate64(Deflate64Decoder.withBuffer(reader))
                }
                CompressionMethod.Bzip2 -> Decompressor.Bzip2(BzDecoder.new(reader))
                CompressionMethod.Zstd -> Decompressor.Zstd(when (val tryResult = Decoder.withBuffer(reader)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) })
                CompressionMethod.Xz -> Decompressor.Xz(XzDecoder.new(reader))
                else -> {
                    return Result.Err(ZipError.UnsupportedArchive("Compression method not supported"))
                }
            })
        }
    }
}
