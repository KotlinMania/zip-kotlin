// port-lint: source compression.rs
package io.github.kotlinmania.zip

import io.github.kotlinmania.flate2.Compress
import io.github.kotlinmania.flate2.Compression
import io.github.kotlinmania.flate2.Decompress
import io.github.kotlinmania.flate2.FlushCompress
import io.github.kotlinmania.flate2.FlushDecompress
import io.github.kotlinmania.flate2.Status

/**
 * Identifies the storage format used to compress a file within a ZIP archive.
 */
public sealed class CompressionMethod(
    public val id: UShort,
) {
    /** Store the file as is without compression */
    public object Stored : CompressionMethod(0u)

    /** Compress the file using Deflate */
    public object Deflated : CompressionMethod(8u)

    /** Compress the file using Deflate64 */
    public object Deflate64 : CompressionMethod(9u)

    /** Compress the file using Bzip2 */
    public object Bzip2 : CompressionMethod(12u)

    /** Compress the file using LZMA */
    public object Lzma : CompressionMethod(14u)

    /** Compress the file using Zstandard */
    public object Zstd : CompressionMethod(93u)

    /** Compress the file using XZ */
    public object Xz : CompressionMethod(95u)

    /** Encrypted using AES */
    public object Aes : CompressionMethod(99u)

    /** Unsupported compression method with its raw ID */
    public data class Unsupported(
        public val rawId: UShort,
    ) : CompressionMethod(rawId)

    override fun equals(other: Any?): Boolean =
        other is CompressionMethod && id == other.id

    override fun hashCode(): Int = id.hashCode()

    override fun toString(): String =
        when (this) {
            Stored -> "Stored"
            Deflated -> "Deflated"
            Deflate64 -> "Deflate64"
            Bzip2 -> "Bzip2"
            Lzma -> "Lzma"
            Zstd -> "Zstd"
            Xz -> "Xz"
            Aes -> "Aes"
            is Unsupported -> "Unsupported($rawId)"
        }

    public fun serializeToU16(): UShort = id

    public fun toU16(): UShort = id

    public companion object {
        public val STORE: CompressionMethod = Stored
        public val SHRINK: CompressionMethod = Unsupported(1u)
        public val REDUCE_1: CompressionMethod = Unsupported(2u)
        public val REDUCE_2: CompressionMethod = Unsupported(3u)
        public val REDUCE_3: CompressionMethod = Unsupported(4u)
        public val REDUCE_4: CompressionMethod = Unsupported(5u)
        public val IMPLODE: CompressionMethod = Unsupported(6u)
        public val DEFLATE: CompressionMethod = Deflated
        public val DEFLATE64: CompressionMethod = Deflate64
        public val PKWARE_IMPLODE: CompressionMethod = Unsupported(10u)
        public val BZIP2: CompressionMethod = Bzip2
        public val LZMA: CompressionMethod = Lzma
        public val IBM_ZOS_CMPSC: CompressionMethod = Unsupported(16u)
        public val IBM_TERSE: CompressionMethod = Unsupported(18u)
        public val ZSTD_DEPRECATED: CompressionMethod = Unsupported(20u)
        public val ZSTD: CompressionMethod = Zstd
        public val MP3: CompressionMethod = Unsupported(94u)
        public val XZ: CompressionMethod = Xz
        public val JPEG: CompressionMethod = Unsupported(96u)
        public val WAVPACK: CompressionMethod = Unsupported(97u)
        public val PPMD: CompressionMethod = Unsupported(98u)
        public val AES: CompressionMethod = Aes

        public fun default(): CompressionMethod = Deflated

        /**
         * Parses a [CompressionMethod] from a raw 16-bit unsigned integer.
         */
        public fun parseFromUShort(valId: UShort): CompressionMethod =
            when (valId.toInt()) {
                0 -> Stored
                8 -> Deflated
                9 -> Deflate64
                12 -> Bzip2
                14 -> Lzma
                93 -> Zstd
                95 -> Xz
                99 -> Aes
                else -> Unsupported(valId)
            }

        public fun parseFromU16(valId: UShort): CompressionMethod = parseFromUShort(valId)

        public fun fromU16(valId: UShort): CompressionMethod = parseFromUShort(valId)
    }
}

/**
 * List of compression methods supported by this library.
 */
public val SUPPORTED_COMPRESSION_METHODS: List<CompressionMethod> =
    listOf(CompressionMethod.Stored, CompressionMethod.Deflated)

/** Raw DEFLATE is the ZIP feature selected by Cargo's flate2/rust_backend. */
internal fun decompressEntry(data: ByteArray, method: CompressionMethod): ByteArray =
    when (method) {
        CompressionMethod.Stored -> data.copyOf()
        CompressionMethod.Deflated -> {
            val decoder = Decompress.new(false)
            val output = mutableListOf<Byte>()
            val status = decoder.decompressVec(data, output, FlushDecompress.Finish)
                .getOrElse { throw ZipError.Io(it.message ?: "Invalid DEFLATE stream", it) }
            if (status != Status.StreamEnd) throw ZipError.Io("Incomplete DEFLATE stream")
            output.toByteArray()
        }
        else -> throw ZipError.UnsupportedArchive("Compression method not supported: $method")
    }

internal fun compressEntry(data: ByteArray, method: CompressionMethod, level: Long?): ByteArray =
    when (method) {
        CompressionMethod.Stored -> data.copyOf()
        CompressionMethod.Deflated -> {
            if (level != null && level !in 0L..9L) throw ZipError.UnsupportedArchive("Unsupported DEFLATE compression level: $level")
            val encoder = Compress.new(level?.let { Compression.new(it.toUInt()) } ?: Compression.default(), false)
            val output = mutableListOf<Byte>()
            val status = encoder.compressVec(data, output, FlushCompress.Finish)
                .getOrElse { throw ZipError.Io(it.message ?: "DEFLATE encoding failed", it) }
            if (status != Status.StreamEnd) throw ZipError.Io("Incomplete DEFLATE output")
            output.toByteArray()
        }
        else -> throw ZipError.UnsupportedArchive("Compression method not supported: $method")
    }

/**
 * Decompressor wrapping a compressed byte stream.
 */
public class Decompressor(
    private val data: ByteArray,
    public val compressionMethod: CompressionMethod,
) {
    private var position: Int = 0
    private val decoded: ByteArray by lazy { decompressEntry(data, compressionMethod) }

    public fun read(buffer: ByteArray, offset: Int = 0, length: Int = buffer.size - offset): Int {
        require(offset >= 0 && length >= 0 && offset <= buffer.size - length)
        if (length == 0 || position >= decoded.size) return 0
        val count = minOf(length, decoded.size - position)
        decoded.copyInto(buffer, destinationOffset = offset, startIndex = position, endIndex = position + count)
        position += count
        return count
    }

    public fun intoInner(): ByteArray = data

    public companion object {
        public fun new(data: ByteArray, compressionMethod: CompressionMethod): Result<Decompressor> =
            if (compressionMethod in SUPPORTED_COMPRESSION_METHODS) {
                Result.success(Decompressor(data, compressionMethod))
            } else {
                Result.failure(ZipError.UnsupportedArchive("Compression method not supported: $compressionMethod"))
            }
    }
}
