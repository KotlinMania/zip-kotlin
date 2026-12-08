// port-lint: source result.rs
package io.github.kotlinmania.zip.result

import io.github.kotlinmania.displaydoc.Display
import io.github.kotlinmania.rustlang.alloc.io.error.new
import io.github.kotlinmania.rustlang.alloc.string.FromUtf8Error
import io.github.kotlinmania.rustlang.core.io.error.ErrorKind
import io.github.kotlinmania.rustlang.core.num.error.TryFromIntError
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.thiserror.Error

// Error types that can be emitted from this library

/**
 * Generic result type with ZipError as its error variant
 */
public typealias ZipResult<T> = Result<T, ZipError>

/**
 * Error type for Zip
 */
public sealed class ZipError {
    /**
     * i/o error: (0)
     */
    public data class Io(public var value: io.github.kotlinmania.rustlang.core.io.error.Error) : ZipError()
    /**
     * invalid Zip archive: (0)
     */
    public data class InvalidArchive(public var value: String) : ZipError()
    /**
     * unsupported Zip archive: (0)
     */
    public data class UnsupportedArchive(public var value: String) : ZipError()
    /**
     * specified file not found in archive
     */
    public data object FileNotFound : ZipError()
    /**
     * The password provided is incorrect
     */
    public data object InvalidPassword : ZipError()

    public companion object {
        /**
         * The text used as an error when a password is required and not supplied
         *
         * ```kotlin
         * import io.github.kotlinmania.rustlang.core.result.Result
         *
         * run {
         *     val matchVal = archive.byIndex(1)
         *     when {
         *         matchVal is Result.Err && matchVal.errValue() is ZipError.UnsupportedArchive && (matchVal.errValue() as ZipError.UnsupportedArchive).value == ZipError.PASSWORD_REQUIRED -> println("a password is needed to unzip this file")
         *         else -> Unit
         *     }
         * }
         * ```
         */
        public val PASSWORD_REQUIRED: String = "Password required to decrypt file"

        public fun from(arg0: DateTimeRangeError): ZipError = ZipError.InvalidArchive("Invalid date or time")

        public fun from(arg0: FromUtf8Error): ZipError = ZipError.InvalidArchive("Invalid UTF-8")
    }
}

public fun fromError(err: ZipError): io.github.kotlinmania.rustlang.core.io.error.Error {
    val kind =
        when (err) {
            is ZipError.Io -> {
                val (err1) = err
                err1.kind()
            }
            is ZipError.InvalidArchive -> ErrorKind.InvalidData
            is ZipError.UnsupportedArchive -> ErrorKind.Unsupported
            ZipError.FileNotFound -> ErrorKind.NotFound
            ZipError.InvalidPassword -> ErrorKind.InvalidInput
        }
    return io.github.kotlinmania.rustlang.core.io.error.Error.new(kind, err)
}

/**
 * Error type for time parsing
 */
public open class DateTimeRangeError : Error {
    public open fun fmt(fmt: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { fmt.append("a date could not be represented within the bounds the MS-DOS date range (1980-2107)"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

    public companion object {
        // TryFromIntError is also an out-of-range error.
        public fun from(value: TryFromIntError): DateTimeRangeError = DateTimeRangeError()
    }
}
