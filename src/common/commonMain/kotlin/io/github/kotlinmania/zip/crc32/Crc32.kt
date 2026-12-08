// port-lint: source crc32.rs
package io.github.kotlinmania.zip.crc32

import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.result.Result

// Helper module to compute a CRC32 checksum

/**
 * Reader that validates the CRC32 when it reaches the EOF.
 */
public open class Crc32Reader<R>(
    public var inner: R,
    public var hasher: Hasher,
    public var check: UInt,
    /**
     * Signals if `inner` stores aes encrypted data.
     * AE-2 encrypted data doesn't use crc and sets the value to 0.
     */
    public var enabled: Boolean,
) {
    public open fun checkMatches(): Boolean = this.check == this.hasher.clone().finalize()

    public open fun intoInner(): R = this.inner

    public companion object {
        /**
         * Get a new Crc32Reader which checks the inner reader against checksum.
         * The check is disabled if `ae2Encrypted == true`.
         */
        public fun <R> new(inner: R, checksum: UInt, ae2Encrypted: Boolean): Crc32Reader<R> = Crc32Reader(inner = inner, hasher = Hasher.new(), check = checksum, enabled = !ae2Encrypted)
    }
}

public fun invalidChecksum(): Error = Error.new(ErrorKind.InvalidData, "Invalid checksum")

public fun <R : Read<R>> Crc32Reader<R>.read(buf: MutableList<UByte>): Result<Int, Error> {
    val count = when (val tryResult = this.inner.read(buf)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Int, Error>(tryResult.errValue()) }
    if (this.enabled) {
        if (count == 0 && !buf.isEmpty() && !this.checkMatches()) {
            return Result.Err<Int, Error>(invalidChecksum())
        }
        this.hasher.update(((buf).subList(0, count)))
    }
    return Result.Ok<Int, Error>(count)
}

public fun <R : Read<R>> Crc32Reader<R>.readToEnd(buf: MutableList<UByte>): Result<Int, Error> {
    val start = buf.size
    val n = when (val tryResult = this.inner.readToEnd(buf)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Int, Error>(tryResult.errValue()) }
    if (this.enabled) {
        this.hasher.update(((buf).subList(start, (buf).size)))
        if (!this.checkMatches()) {
            return Result.Err<Int, Error>(invalidChecksum())
        }
    }
    return Result.Ok<Int, Error>(n)
}

public fun <R : Read<R>> Crc32Reader<R>.readToString(buf: String): Result<Int, Error> {
    val start = buf.length
    val n = when (val tryResult = this.inner.readToString(buf)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Int, Error>(tryResult.errValue()) }
    if (this.enabled) {
        this.hasher.update(((buf.encodeToByteArray().map { it.toUByte() }).subList(start, (buf.encodeToByteArray().map { it.toUByte() }).size)))
        if (!this.checkMatches()) {
            return Result.Err<Int, Error>(invalidChecksum())
        }
    }
    return Result.Ok<Int, Error>(n)
}
