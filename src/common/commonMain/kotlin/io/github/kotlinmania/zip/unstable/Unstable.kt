// port-lint: source unstable.rs
@file:OptIn(ExperimentalUnsignedTypes::class)

package io.github.kotlinmania.zip.unstable

import io.github.kotlinmania.rustlang.core.U128
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.zip.write.FileOptionExtension
import io.github.kotlinmania.zip.write.FileOptions

/**
 * Unstable methods for [FileOptions].
 */
public interface FileOptionsExt<T> {
    /**
     * Write the file with the given password using the deprecated ZipCrypto algorithm.
     *
     * This is not recommended for new archives, as ZipCrypto is not secure.
     */
    public fun withDeprecatedEncryption(password: List<UByte>): T
}

public fun <T : FileOptionExtension> FileOptions<T>.withDeprecatedEncryptionFileOptionsExt(password: List<UByte>): FileOptions<T> = this.withDeprecatedEncryption(password)

/**
 * Helper methods for writing unsigned integers in little-endian form.
 */
public interface LittleEndianWriteExt<T> : Write<T> {
    public fun writeU16Le(input: UShort): Result<Unit, Error> = this.writeAll(run { val rawBits = input.toUInt(); ubyteArrayOf(rawBits.toUByte(), (rawBits shr 8).toUByte()) })

    public fun writeU32Le(input: UInt): Result<Unit, Error> = this.writeAll(run { val rawBits = input; ubyteArrayOf(rawBits.toUByte(), (rawBits shr 8).toUByte(), (rawBits shr 16).toUByte(), (rawBits shr 24).toUByte()) })

    public fun writeU64Le(input: ULong): Result<Unit, Error> = this.writeAll(run { val rawBits = input; ubyteArrayOf(rawBits.toUByte(), (rawBits shr 8).toUByte(), (rawBits shr 16).toUByte(), (rawBits shr 24).toUByte(), (rawBits shr 32).toUByte(), (rawBits shr 40).toUByte(), (rawBits shr 48).toUByte(), (rawBits shr 56).toUByte()) })

    public fun writeU128Le(input: U128): Result<Unit, Error> = this.writeAll(input.toLeBytes())
}

/**
 * Helper methods for reading unsigned integers in little-endian form.
 */
public interface LittleEndianReadExt<T> : Read<T> {
    public fun readU16Le(): Result<UShort, Error> {
        val out = UByteArray(2) { 0u.toUByte() }
        when (val tryResult = this.readExact(out)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<UShort, Error>(tryResult.errValue()) }
        return Result.Ok<UShort, Error>(run { val bytesTmp0 = out; ((bytesTmp0[1].toInt() shl 8) or bytesTmp0[0].toInt()).toUShort() })
    }

    public fun readU32Le(): Result<UInt, Error> {
        val out = UByteArray(4) { 0u.toUByte() }
        when (val tryResult = this.readExact(out)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<UInt, Error>(tryResult.errValue()) }
        return Result.Ok<UInt, Error>(run { val bytesTmp1 = out; ((bytesTmp1[3].toUInt() shl 24) or (bytesTmp1[2].toUInt() shl 16) or (bytesTmp1[1].toUInt() shl 8) or bytesTmp1[0].toUInt()) })
    }

    public fun readU64Le(): Result<ULong, Error> {
        val out = UByteArray(8) { 0u.toUByte() }
        when (val tryResult = this.readExact(out)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<ULong, Error>(tryResult.errValue()) }
        return Result.Ok<ULong, Error>(run { val bytesTmp2 = out; ((bytesTmp2[7].toULong() shl 56) or (bytesTmp2[6].toULong() shl 48) or (bytesTmp2[5].toULong() shl 40) or (bytesTmp2[4].toULong() shl 32) or (bytesTmp2[3].toULong() shl 24) or (bytesTmp2[2].toULong() shl 16) or (bytesTmp2[1].toULong() shl 8) or bytesTmp2[0].toULong()) })
    }
}

/**
 * Converts a path to the ZIP format (forward-slash-delimited and normalized).
 */
public fun pathToString(path: Path): String {
    var maybeOriginal = null
    when (val matchVal = path.toStr()) {
        null -> {}
        else -> {
            val original = matchVal
            if (original.isEmpty() || original == "." || original == "..") {
                return "".intoBoxedStr()
            }
            if (original.startsWith(MAIN_SEPARATOR)) {
                if (original.len() == 1) {
                    return MAIN_SEPARATOR.toString().intoBoxedStr()
                } else if ((MAIN_SEPARATOR == '/' || !original[1 until original.size].contains(MAIN_SEPARATOR)) && !original.endsWith('.') && !original.contains(listOf(MAIN_SEPARATOR, MAIN_SEPARATOR)) && !original.contains(listOf(MAIN_SEPARATOR, '.', MAIN_SEPARATOR)) && !original.contains(listOf(MAIN_SEPARATOR, '.', '.', MAIN_SEPARATOR))) {
                    maybeOriginal = original[1 until original.size]
                }
            } else if (!original.contains(MAIN_SEPARATOR)) {
                return original.into()
            }
        }
    }
    var recreate = maybeOriginal == null
    val normalizedComponents = mutableListOf()
    for (component in path.components()) {
        when (component) {
            is Component.Normal -> {
                val (osStr) = component
                when (val matchVal1 = osStr.toStr()) {
                    null -> {
                        recreate = true
                        normalizedComponents.add(osStr.toStringLossy())
                    }
                    else -> {
                        val validStr = matchVal1
                        normalizedComponents.add(validStr)
                    }
                }
            }
            Component.ParentDir -> {
                recreate = true
                normalizedComponents.removeLastOrNull()
            }
            else -> {
                recreate = true
            }
        }
    }
    return if (recreate) {
        normalizedComponents.join("/").into()
    } else {
        maybeOriginal!!.into()
    }
}
