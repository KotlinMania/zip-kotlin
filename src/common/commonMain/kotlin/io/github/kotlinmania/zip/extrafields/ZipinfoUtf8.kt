// port-lint: source extra_fields/zipinfo_utf8.rs
package io.github.kotlinmania.zip.extrafields

import io.github.kotlinmania.crc32fast.Hasher
import io.github.kotlinmania.rustlang.alloc.io.read.Read
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.mem.PrimitiveLayouts
import io.github.kotlinmania.rustlang.core.mem.sizeOf
import io.github.kotlinmania.rustlang.core.num.checkedSub
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.zip.result.ZipError
import io.github.kotlinmania.zip.result.ZipResult

/**
 * Info-ZIP Unicode Path Extra Field (0x7075) or Unicode Comment Extra Field (0x6375), as
 * specified in APPNOTE 4.6.8 and 4.6.9
 */
public open class UnicodeExtraField(
    public var crc32: UInt,
    public var content: List<UByte>,
) {
    public open fun clone(): UnicodeExtraField = UnicodeExtraField(crc32, content)

    override fun toString(): String = "UnicodeExtraField(crc32=$crc32, content=$content)"

    /**
     * Verifies the checksum and returns the content.
     */
    public open fun unwrapValid(asciiField: List<UByte>): ZipResult<List<UByte>> {
        val crc32 = Hasher.new()
        crc32.update(asciiField)
        val actualCrc32 = crc32.finalize()
        if (this.crc32 != actualCrc32) {
            return Result.Err(ZipError.InvalidArchive("CRC32 checksum failed on Unicode extra field"))
        }
        return Result.Ok(this.content)
    }

    public companion object {
        public fun <R : Read<R>> tryFromReader(reader: R, len: UShort): ZipResult<UnicodeExtraField> {
            // Read and discard version byte
            when (val tryResult = reader.readExact(mutableListOf(0u.toUByte()))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            val crc32 = when (val tryResult = reader.readU32Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            val contentLen = when (val tryResult = run { val optRecv0 = (len.toInt()).checkedSub(sizeOf<UByte>(typeLayoutT = PrimitiveLayouts.U8) + sizeOf<UInt>(typeLayoutT = PrimitiveLayouts.U32)); val optErr0 = ZipError.InvalidArchive("Unicode extra field is too small"); if (optRecv0 != null) Result.Ok<Int, ZipError>(optRecv0) else Result.Err<Int, ZipError>(optErr0) }) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            val content = Vec.fromElem(0u.toUByte(), contentLen).intoBoxedSlice()
            when (val tryResult = reader.readExact(content)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            return Result.Ok(UnicodeExtraField(crc32 = crc32, content = content))
        }
    }
}
