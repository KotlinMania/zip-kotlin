// port-lint: source extra_fields/extended_timestamp.rs
@file:OptIn(ExperimentalUnsignedTypes::class)

package io.github.kotlinmania.zip.extrafields

import io.github.kotlinmania.rustlang.alloc.io.read.Read
import io.github.kotlinmania.rustlang.core.num.countOnes
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.zip.result.ZipError
import io.github.kotlinmania.zip.result.ZipResult

/**
 * extended timestamp, as described in <https://libzip.org/specifications/extrafld.txt>
 */
public open class ExtendedTimestamp(
    internal var modTime: UInt?,
    internal var acTime: UInt?,
    internal var crTime: UInt?,
) {
    public open fun clone(): ExtendedTimestamp = ExtendedTimestamp(modTime, acTime, crTime)

    override fun toString(): String = "ExtendedTimestamp(modTime=$modTime, acTime=$acTime, crTime=$crTime)"

    /**
     * returns the last modification timestamp, if defined, as UNIX epoch seconds
     */
    public open fun modTime(): UInt? = this.modTime

    /**
     * returns the last access timestamp, if defined, as UNIX epoch seconds
     */
    public open fun acTime(): UInt? = this.acTime

    /**
     * returns the creation timestamp, if defined, as UNIX epoch seconds
     */
    public open fun crTime(): UInt? = this.crTime

    public companion object {
        /**
         * creates an extended timestamp struct by reading the required bytes from the reader.
         *
         * This method assumes that the length has already been read, therefore
         * it must be passed as an argument
         */
        public fun <R> tryFromReader(reader: R, len: UShort): ZipResult<ExtendedTimestamp> where R : Read<R> {
            val flags = ubyteArrayOf(0u.toUByte())
            when (val tryResult = reader.readExact(flags.toMutableList())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            val flags1 = flags[0]
            // the `flags` field refers to the local headers and might not correspond
            // to the len field. If the length field is 1+4, we assume that only
            // the modification time has been set
            // > Those times that are present will appear in the order indicated, but
            // > any combination of times may be omitted.  (Creation time may be
            // > present without access time, for example.)  TSize should equal
            // > (1 + 4*(number of set bits in Flags)), as the block is currently
            // > defined.
            if (len != 5u.toUShort() && len.toUInt() != 1u + 4u * flags1.countOnes()) {
                // panic("found len (len) and flags (flags:08b)");
                return Result.Err(ZipError.UnsupportedArchive("flags and len don't match in extended timestamp field"))
            }
            if (flags1 and 0xF8u.toUByte() != 0u.toUByte()) {
                return Result.Err(ZipError.UnsupportedArchive("found unsupported timestamps in the extended timestamp header"))
            }
            val modTime =
                if ((flags1 and 0x1u.toUByte() == 0x1u.toUByte()) || len == 5u.toUShort()) {
                    when (val tryResult = reader.readU32Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                } else {
                    null
                }
            val acTime =
                if (flags1 and 0x2u.toUByte() == 0x2u.toUByte() && len > 5u.toUShort()) {
                    when (val tryResult = reader.readU32Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                } else {
                    null
                }
            val crTime =
                if (flags1 and 0x4u.toUByte() == 0x4u.toUByte() && len > 5u.toUShort()) {
                    when (val tryResult = reader.readU32Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                } else {
                    null
                }
            return Result.Ok(ExtendedTimestamp(modTime = modTime, acTime = acTime, crTime = crTime))
        }
    }
}
