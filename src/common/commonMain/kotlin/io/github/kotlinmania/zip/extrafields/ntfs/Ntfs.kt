// port-lint: source extra_fields/ntfs.rs
package io.github.kotlinmania.zip.extrafields.ntfs

import io.github.kotlinmania.nttime.FileTime
import io.github.kotlinmania.rustlang.alloc.io.read.Read
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.zip.result.ZipError
import io.github.kotlinmania.zip.result.ZipResult

/**
 * The NTFS extra field as described in [PKWARE's APPNOTE.TXT v6.3.9].
 *
 * This field stores [Windows file times], which are 64-bit unsigned integer
 * values that represents the number of 100-nanosecond intervals that have
 * elapsed since "1601-01-01 00:00:00 UTC".
 *
 * [PKWARE's APPNOTE.TXT v6.3.9]: https://pkware.cachefly.net/webdocs/casestudies/APPNOTE.TXT
 * [Windows file times]: https://docs.microsoft.com/en-us/windows/win32/sysinfo/file-times
 */
public open class Ntfs(
    internal var mtime: ULong,
    internal var atime: ULong,
    internal var ctime: ULong,
) {
    public open fun clone(): Ntfs = Ntfs(mtime, atime, ctime)

    override fun toString(): String = "Ntfs(mtime=$mtime, atime=$atime, ctime=$ctime)"

    /**
     * Returns the file last modification time as a file time.
     */
    public open fun mtime(): ULong = this.mtime

    /**
     * Returns the file last modification time as a file time.
     */
    public open fun modifiedFileTime(): FileTime = FileTime.new(this.mtime)

    /**
     * Returns the file last access time as a file time.
     */
    public open fun atime(): ULong = this.atime

    /**
     * Returns the file last access time as a file time.
     */
    public open fun accessedFileTime(): FileTime = FileTime.new(this.atime)

    /**
     * Returns the file creation time as a file time.
     */
    public open fun ctime(): ULong = this.ctime

    /**
     * Returns the file creation time as a file time.
     */
    public open fun createdFileTime(): FileTime = FileTime.new(this.ctime)

    public companion object {
        /**
         * Creates a NTFS extra field struct by reading the required bytes from the
         * reader.
         *
         * This method assumes that the length has already been read, therefore it
         * must be passed as an argument.
         */
        public fun <R> tryFromReader(reader: R, len: UShort): ZipResult<Ntfs> where R : Read<R> {
            if (len != 32u.toUShort()) {
                return Result.Err(ZipError.UnsupportedArchive("NTFS extra field has an unsupported length"))
            }
            // Read reserved for future use.
            when (val tryResult = reader.readU32Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            val tag = when (val tryResult = reader.readU16Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            if (tag != 0x0001u.toUShort()) {
                return Result.Err(ZipError.UnsupportedArchive("NTFS extra field has an unsupported attribute tag"))
            }
            val size = when (val tryResult = reader.readU16Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            if (size != 24u.toUShort()) {
                return Result.Err(ZipError.UnsupportedArchive("NTFS extra field has an unsupported attribute size"))
            }
            val mtime = when (val tryResult = reader.readU64Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            val atime = when (val tryResult = reader.readU64Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            val ctime = when (val tryResult = reader.readU64Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            return Result.Ok(Ntfs(mtime = mtime, atime = atime, ctime = ctime))
        }
    }
}
