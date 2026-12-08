// port-lint: source spec.rs
@file:OptIn(ExperimentalUnsignedTypes::class)

package io.github.kotlinmania.zip.spec

import io.github.kotlinmania.rustlang.alloc.io.read.Read
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.cmp.min
import io.github.kotlinmania.rustlang.core.io.error.ErrorKind
import io.github.kotlinmania.rustlang.core.io.seek.Seek
import io.github.kotlinmania.rustlang.core.io.seek.SeekFrom
import io.github.kotlinmania.rustlang.core.io.write.Write
import io.github.kotlinmania.rustlang.core.mem.PrimitiveLayouts
import io.github.kotlinmania.rustlang.core.mem.TransparentTypeLayout
import io.github.kotlinmania.rustlang.core.mem.TypeLayout
import io.github.kotlinmania.rustlang.core.mem.UnresolvedTypeLayout
import io.github.kotlinmania.rustlang.core.mem.alignUpBytes
import io.github.kotlinmania.rustlang.core.mem.allocateNativeCell
import io.github.kotlinmania.rustlang.core.mem.constPtrFromRustCast
import io.github.kotlinmania.rustlang.core.mem.kmCompareValues
import io.github.kotlinmania.rustlang.core.mem.maybeuninit.MaybeUninit
import io.github.kotlinmania.rustlang.core.mem.mutPtrFromRustCast
import io.github.kotlinmania.rustlang.core.mem.sizeOf
import io.github.kotlinmania.rustlang.core.mem.zeroed
import io.github.kotlinmania.rustlang.core.num.fromLeUInt
import io.github.kotlinmania.rustlang.core.num.fromLeULong
import io.github.kotlinmania.rustlang.core.num.fromLeUShort
import io.github.kotlinmania.rustlang.core.num.saturatingAdd
import io.github.kotlinmania.rustlang.core.num.saturatingMul
import io.github.kotlinmania.rustlang.core.num.saturatingSub
import io.github.kotlinmania.rustlang.core.num.toLe
import io.github.kotlinmania.rustlang.core.ptr.ConstPtr
import io.github.kotlinmania.rustlang.core.ptr.MutPtr
import io.github.kotlinmania.rustlang.core.ptr.constptr.len
import io.github.kotlinmania.rustlang.core.ptr.mutptr.len
import io.github.kotlinmania.rustlang.core.ptr.mutptr.write
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.rustlang.core.str.rustChars
import io.github.kotlinmania.zip.read.config.ArchiveOffset
import io.github.kotlinmania.zip.read.magicfinder.Backwards
import io.github.kotlinmania.zip.read.magicfinder.Forward
import io.github.kotlinmania.zip.read.magicfinder.MagicFinder
import io.github.kotlinmania.zip.read.magicfinder.OptimisticMagicFinder
import io.github.kotlinmania.zip.read.magicfinder.new
import io.github.kotlinmania.zip.read.magicfinder.next
import io.github.kotlinmania.zip.read.magicfinder.repurpose
import io.github.kotlinmania.zip.read.seek
import io.github.kotlinmania.zip.result.ZipError
import io.github.kotlinmania.zip.result.ZipResult
import io.github.kotlinmania.zip.types.ZipCentralEntryBlock

// Convert all the fields of a struct *from* little-endian representations.
//
// Convert all the fields of a struct *into* little-endian representations.
//
// Implement `fromLe()` and `toLe()`, providing the field specification to both macros
// and methods.

/**
 * "Magic" header values used in the zip spec to locate metadata records.
 *
 * These values currently always take up a fixed four bytes, so we can parse and wrap them in this
 * struct to enforce some small amount of type safety.
 */
public open class Magic internal constructor(
    public val fieldStorage: MutPtr,
    public val fieldLayout: TypeLayout<UInt> = PrimitiveLayouts.U32,
) {
    public var field0: UInt
        get() = value
        set(v) {
            value = v
        }

    public var value: UInt
        get() = fieldLayout.readNative(fieldStorage.rawAddress)
        set(value) { fieldLayout.writeNative(fieldStorage.rawAddress, value) }

    internal constructor(value: UInt, fieldLayout: TypeLayout<UInt> = PrimitiveLayouts.U32) : this(allocateNativeCell(value, fieldLayout), fieldLayout)

    public fun pointerLayout(): TypeLayout<Magic> = TransparentTypeLayout(fieldLayout, { ptr, layout -> Magic(ptr, layout) }, { it.value })

    public open fun clone(): Magic = Magic(value, fieldLayout)

    public open fun toLeBytes(): UByteArray = run { val rawBits = this.value; ubyteArrayOf(rawBits.toUByte(), (rawBits shr 8).toUByte(), (rawBits shr 16).toUByte(), (rawBits shr 24).toUByte()) }

    public open fun fromLe(): Magic = Magic(fromLeUInt(this.value), fieldLayout = PrimitiveLayouts.U32)

    public open fun toLe(): Magic = Magic(this.value.toLe(), fieldLayout = PrimitiveLayouts.U32)

    public companion object {
        public operator fun invoke(value: UInt, fieldLayout: TypeLayout<UInt> = PrimitiveLayouts.U32): Magic = Magic(value, fieldLayout)

        public fun fromFieldStorage(fieldStorage: MutPtr, fieldLayout: TypeLayout<UInt> = PrimitiveLayouts.U32): Magic = Magic(fieldStorage, fieldLayout)

        public fun literal(x: UInt, fieldLayout: TypeLayout<UInt> = PrimitiveLayouts.U32): Magic = Magic(x, fieldLayout = fieldLayout)

        public fun fromLeBytes(bytes: UByteArray, fieldLayout: TypeLayout<UInt> = PrimitiveLayouts.U32): Magic = Magic(run { val bytesTmp0 = bytes; ((bytesTmp0[3].toUInt() shl 24) or (bytesTmp0[2].toUInt() shl 16) or (bytesTmp0[1].toUInt() shl 8) or bytesTmp0[0].toUInt()) }, fieldLayout = fieldLayout)

        public val LOCAL_FILE_HEADER_SIGNATURE: Magic = Magic.literal(0x04034b50u, fieldLayout = PrimitiveLayouts.U32)

        public val CENTRAL_DIRECTORY_HEADER_SIGNATURE: Magic = Magic.literal(0x02014b50u, fieldLayout = PrimitiveLayouts.U32)

        public val CENTRAL_DIRECTORY_END_SIGNATURE: Magic = Magic.literal(0x06054b50u, fieldLayout = PrimitiveLayouts.U32)

        public val ZIP64_CENTRAL_DIRECTORY_END_SIGNATURE: Magic = Magic.literal(0x06064b50u, fieldLayout = PrimitiveLayouts.U32)

        public val ZIP64_CENTRAL_DIRECTORY_END_LOCATOR_SIGNATURE: Magic = Magic.literal(0x07064b50u, fieldLayout = PrimitiveLayouts.U32)
    }
}

/**
 * Similar to [Magic], but used for extra field tags as per section 4.5.3 of APPNOTE.TXT.
 */
public open class ExtraFieldMagic internal constructor(
    public val fieldStorage: MutPtr,
    public val fieldLayout: TypeLayout<UShort> = PrimitiveLayouts.U16,
) {
    public var field0: UShort
        get() = value
        set(v) {
            value = v
        }

    public var value: UShort
        get() = fieldLayout.readNative(fieldStorage.rawAddress)
        set(value) { fieldLayout.writeNative(fieldStorage.rawAddress, value) }

    internal constructor(value: UShort, fieldLayout: TypeLayout<UShort> = PrimitiveLayouts.U16) : this(allocateNativeCell(value, fieldLayout), fieldLayout)

    public fun pointerLayout(): TypeLayout<ExtraFieldMagic> = TransparentTypeLayout(fieldLayout, { ptr, layout -> ExtraFieldMagic(ptr, layout) }, { it.value })

    public open fun clone(): ExtraFieldMagic = ExtraFieldMagic(value, fieldLayout)

    // Note: maybe try to use this for parsing extra fields as well as writing them?
    public open fun toLeBytes(): UByteArray = run { val rawBits = this.value.toUInt(); ubyteArrayOf(rawBits.toUByte(), (rawBits shr 8).toUByte()) }

    public open fun fromLe(): ExtraFieldMagic = ExtraFieldMagic(fromLeUShort(this.value), fieldLayout = PrimitiveLayouts.U16)

    public open fun toLe(): ExtraFieldMagic = ExtraFieldMagic(this.value.toLe(), fieldLayout = PrimitiveLayouts.U16)

    public companion object {
        public operator fun invoke(value: UShort, fieldLayout: TypeLayout<UShort> = PrimitiveLayouts.U16): ExtraFieldMagic = ExtraFieldMagic(value, fieldLayout)

        public fun fromFieldStorage(fieldStorage: MutPtr, fieldLayout: TypeLayout<UShort> = PrimitiveLayouts.U16): ExtraFieldMagic = ExtraFieldMagic(fieldStorage, fieldLayout)

        public fun literal(x: UShort, fieldLayout: TypeLayout<UShort> = PrimitiveLayouts.U16): ExtraFieldMagic = ExtraFieldMagic(x, fieldLayout = fieldLayout)

        public fun fromLeBytes(bytes: UByteArray, fieldLayout: TypeLayout<UShort> = PrimitiveLayouts.U16): ExtraFieldMagic = ExtraFieldMagic(run { val bytesTmp1 = bytes; ((bytesTmp1[1].toInt() shl 8) or bytesTmp1[0].toInt()).toUShort() }, fieldLayout = fieldLayout)

        public val ZIP64_EXTRA_FIELD_TAG: ExtraFieldMagic = ExtraFieldMagic.literal(0x0001u.toUShort(), fieldLayout = PrimitiveLayouts.U16)
    }
}

/**
 * The file size at which a ZIP64 record becomes necessary.
 *
 * If a file larger than this threshold attempts to be written, compressed or uncompressed, and
 * [`FileOptions.largeFile`](write.FileOptions) was not true, then [ZipWriter] will
 * raise an [io.Error] with [io.ErrorKind.Other].
 *
 * If the zip file itself is larger than this value, then a zip64 central directory record will be
 * written to the end of the file.
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.alloc.io.bufread.BufRead
 * import io.github.kotlinmania.rustlang.alloc.io.read.Read
 * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
 * import io.github.kotlinmania.rustlang.core.error.Error
 * import io.github.kotlinmania.rustlang.core.io.error.ErrorKind
 * import io.github.kotlinmania.rustlang.core.result.Result
 * import io.github.kotlinmania.rustlang.std.io.Cursor
 * import io.github.kotlinmania.rustlang.std.io.Seek
 * import io.github.kotlinmania.rustlang.std.io.Write
 * import zip.CompressionMethod
 * import zip.ZIP64_BYTES_THR
 * import zip.ZipWriter
 * import zip.write.SimpleFileOptions
 *
 * var zip = ZipWriter.new(Cursor.new(Vec.new()))
 * // Writing an extremely large file for this test is faster without compression.
 * val options = SimpleFileOptions.default().compressionMethod(CompressionMethod.Stored)
 * val bigLen: Int = (ZIP64_BYTES_THR.toInt()) + 1
 * val bigBuf = Vec.fromElem(0u.toUByte(), bigLen)
 * when (val tryResult = zip.startFile("zero.dat", options)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
 * // This is too big!
 * val res = zip.writeAll((bigBuf).asSlice()).err().unwrap()
 * check(res.kind() == ErrorKind.Other)
 * val description = RustAllocString.from("$res")
 * check(description == "Large file option has not been set")
 * // Attempting to write anything further to the same zip will still succeed, but the previous
 * // failing entry has been removed.
 * when (val tryResult = zip.startFile("one.dat", options)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
 * val zip1 = when (val tryResult = zip.finishIntoReadable()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
 * val names = zip1.fileNames().collect()
 * check(names.asSlice() == listOf("one.dat"))
 * // Create a new zip output.
 * var zip2 = ZipWriter.new(Cursor.new(Vec.new()))
 * // This time, create a zip64 record for the file.
 * val options1 = options.largeFile(true)
 * when (val tryResult = zip2.startFile("zero.dat", options1)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
 * // This succeeds because we specified that it could be a large file.
 * check(zip2.writeAll((bigBuf).asSlice()).isOk())
 * return Result.Ok(Unit)
 * ```
 */
public val ZIP64_BYTES_THR: ULong = UInt.MAX_VALUE.toULong()

/**
 * The number of entries within a single zip necessary to allocate a zip64 central
 * directory record.
 *
 * If more than this number of entries is written to a [ZipWriter], then [ZipWriter.finish]
 * will write out extra zip64 data to the end of the zip file.
 */
public val ZIP64_ENTRY_THR: Int = UShort.MAX_VALUE.toInt()

/**
 * # Safety
 *
 * - No padding/uninit bytes
 * - All bytes patterns must be valid
 * - No cell, pointers
 *
 * See `bytemuck.Pod` for more details.
 */
public interface Pod<T> {
    public fun zeroed(): T = MaybeUninit.zeroed(UnresolvedTypeLayout<T>()).assumeInit()

    public fun asBytes(): List<UByte> = Slice.fromRawParts((constPtrFromRustCast(this)).let { ptrSrc -> ConstPtr(ptrSrc.rawAddress, ptrSrc.rawMeta) }, sizeOf<T>(typeLayoutT = UnresolvedTypeLayout<T>()))

    public fun asBytesMut(): MutableList<UByte> = Slice.fromRawPartsMut((mutPtrFromRustCast(this)).let { ptrSrc -> MutPtr(ptrSrc.rawAddress, ptrSrc.rawMeta) }, sizeOf<T>(typeLayoutT = UnresolvedTypeLayout<T>()))

    public companion object {
        public fun <T> zeroed(): T = null
    }
}

public interface FixedSizeBlock<SelfType : FixedSizeBlock<SelfType>> : Pod<SelfType> {
    public val MAGIC: Magic

    public fun magic(): Magic

    public val WRONG_MAGIC_ERROR: ZipError

    public fun fromLe(): SelfType

    public fun <R : Read<R>> parse(reader: R): ZipResult<SelfType> {
        val block = this.zeroed()
        when (val tryResult = reader.readExact(block.asBytesMut())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
        val block1 = this.fromLe(block)
        if (block1.magic() != this.MAGIC) {
            return Result.Err(this.WRONG_MAGIC_ERROR)
        }
        return Result.Ok(block1)
    }

    public fun toLe(): SelfType

    public fun <T : Write<T>> write(writer: T): ZipResult<Unit> {
        val block = this.toLe()
        when (val tryResult = writer.writeAll(block.asBytes())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
        return Result.Ok(Unit)
    }
}

public open class Zip32CDEBlock(
    internal var magic: Magic,
    public var diskNumber: UShort,
    public var diskWithCentralDirectory: UShort,
    public var numberOfFilesOnThisDisk: UShort,
    public var numberOfFiles: UShort,
    public var centralDirectorySize: UInt,
    public var centralDirectoryOffset: UInt,
    public var zipFileCommentLength: UShort,
) : Pod<Zip32CDEBlock>, FixedSizeBlock<Zip32CDEBlock> {
    public open fun clone(): Zip32CDEBlock = Zip32CDEBlock(magic, diskNumber, diskWithCentralDirectory, numberOfFilesOnThisDisk, numberOfFiles, centralDirectorySize, centralDirectoryOffset, zipFileCommentLength)

    override fun toString(): String = "Zip32CDEBlock(magic=$magic, diskNumber=$diskNumber, diskWithCentralDirectory=$diskWithCentralDirectory, numberOfFilesOnThisDisk=$numberOfFilesOnThisDisk, numberOfFiles=$numberOfFiles, centralDirectorySize=$centralDirectorySize, centralDirectoryOffset=$centralDirectoryOffset, zipFileCommentLength=$zipFileCommentLength)"

    public override val MAGIC: Magic
        get() = Companion.MAGIC

    public override fun magic(): Magic = this.magic

    public override val WRONG_MAGIC_ERROR: ZipError
        get() = Companion.WRONG_MAGIC_ERROR

    public override fun fromLe(): Zip32CDEBlock {
        this.magic = Magic.fromLe(this.magic)
        this.diskNumber = fromLeUShort(this.diskNumber)
        this.diskWithCentralDirectory = fromLeUShort(this.diskWithCentralDirectory)
        this.numberOfFilesOnThisDisk = fromLeUShort(this.numberOfFilesOnThisDisk)
        this.numberOfFiles = fromLeUShort(this.numberOfFiles)
        this.centralDirectorySize = fromLeUInt(this.centralDirectorySize)
        this.centralDirectoryOffset = fromLeUInt(this.centralDirectoryOffset)
        this.zipFileCommentLength = fromLeUShort(this.zipFileCommentLength)
        return this
    }

    public override fun toLe(): Zip32CDEBlock {
        this.magic = Magic.toLe(this.magic)
        this.diskNumber = this.diskNumber.toLe()
        this.diskWithCentralDirectory = this.diskWithCentralDirectory.toLe()
        this.numberOfFilesOnThisDisk = this.numberOfFilesOnThisDisk.toLe()
        this.numberOfFiles = this.numberOfFiles.toLe()
        this.centralDirectorySize = this.centralDirectorySize.toLe()
        this.centralDirectoryOffset = this.centralDirectoryOffset.toLe()
        this.zipFileCommentLength = this.zipFileCommentLength.toLe()
        return this
    }

    public companion object {
        public val MAGIC: Magic = Magic.CENTRAL_DIRECTORY_END_SIGNATURE

        public val WRONG_MAGIC_ERROR: ZipError = ZipError.InvalidArchive("Invalid digital signature header")
    }
}

public open class Zip32CentralDirectoryEnd(
    public var diskNumber: UShort,
    public var diskWithCentralDirectory: UShort,
    public var numberOfFilesOnThisDisk: UShort,
    public var numberOfFiles: UShort,
    public var centralDirectorySize: UInt,
    public var centralDirectoryOffset: UInt,
    public var zipFileComment: List<UByte>,
) {
    override fun toString(): String = "Zip32CentralDirectoryEnd(diskNumber=$diskNumber, diskWithCentralDirectory=$diskWithCentralDirectory, numberOfFilesOnThisDisk=$numberOfFilesOnThisDisk, numberOfFiles=$numberOfFiles, centralDirectorySize=$centralDirectorySize, centralDirectoryOffset=$centralDirectoryOffset, zipFileComment=$zipFileComment)"

    public open fun intoBlockAndComment(): Pair<Zip32CDEBlock, List<UByte>> {
        val diskNumber = this.diskNumber
        val diskWithCentralDirectory = this.diskWithCentralDirectory
        val numberOfFilesOnThisDisk = this.numberOfFilesOnThisDisk
        val numberOfFiles = this.numberOfFiles
        val centralDirectorySize = this.centralDirectorySize
        val centralDirectoryOffset = this.centralDirectoryOffset
        val zipFileComment = this.zipFileComment
        val block = Zip32CDEBlock(magic = Zip32CDEBlock.MAGIC, diskNumber = diskNumber, diskWithCentralDirectory = diskWithCentralDirectory, numberOfFilesOnThisDisk = numberOfFilesOnThisDisk, numberOfFiles = numberOfFiles, centralDirectorySize = centralDirectorySize, centralDirectoryOffset = centralDirectoryOffset, zipFileCommentLength = zipFileComment.size.toUShort())
        return Pair(block, zipFileComment)
    }

    public open fun <T : Write<T>> write(writer: T): ZipResult<Unit> {
        val (block, comment) = this.intoBlockAndComment()
        if (comment.size > UShort.MAX_VALUE.toInt()) {
            return Result.Err(ZipError.InvalidArchive("EOCD comment length exceeds u16::MAX"))
        }
        when (val tryResult = block.write(writer)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        when (val tryResult = writer.writeAll(comment)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
        return Result.Ok(Unit)
    }

    public open fun mayBeZip64(): Boolean = this.numberOfFiles == UShort.MAX_VALUE || this.centralDirectoryOffset == UInt.MAX_VALUE

    public companion object {
        public fun <T : Read<T>> parse(reader: T): ZipResult<Zip32CentralDirectoryEnd> {
            val structVal = when (val tryResult = Zip32CDEBlock.parse(reader)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
            val diskNumber = structVal.diskNumber
            val diskWithCentralDirectory = structVal.diskWithCentralDirectory
            val numberOfFilesOnThisDisk = structVal.numberOfFilesOnThisDisk
            val numberOfFiles = structVal.numberOfFiles
            val centralDirectorySize = structVal.centralDirectorySize
            val centralDirectoryOffset = structVal.centralDirectoryOffset
            val zipFileCommentLength = structVal.zipFileCommentLength
            val zipFileComment = Vec.fromElem(0u.toUByte(), zipFileCommentLength.toInt()).intoBoxedSlice()
            when (val matchVal = reader.readExact(zipFileComment)) {
                is Result.Err -> {
                    val e = matchVal.errValue()
                    if (e.kind() == ErrorKind.UnexpectedEof) {
                        return Result.Err(ZipError.InvalidArchive("EOCD comment exceeds file boundary"))
                    }
                    return Result.Err(e.into())
                }
                else -> {}
            }
            return Result.Ok(Zip32CentralDirectoryEnd(diskNumber = diskNumber, diskWithCentralDirectory = diskWithCentralDirectory, numberOfFilesOnThisDisk = numberOfFilesOnThisDisk, numberOfFiles = numberOfFiles, centralDirectorySize = centralDirectorySize, centralDirectoryOffset = centralDirectoryOffset, zipFileComment = zipFileComment))
        }
    }
}

public open class Zip64CDELocatorBlock(
    internal var magic: Magic,
    public var diskWithCentralDirectory: UInt,
    public var endOfCentralDirectoryOffset: ULong,
    public var numberOfDisks: UInt,
) : Pod<Zip64CDELocatorBlock>, FixedSizeBlock<Zip64CDELocatorBlock> {
    public open fun clone(): Zip64CDELocatorBlock = Zip64CDELocatorBlock(magic, diskWithCentralDirectory, endOfCentralDirectoryOffset, numberOfDisks)

    public override val MAGIC: Magic
        get() = Companion.MAGIC

    public override fun magic(): Magic = this.magic

    public override val WRONG_MAGIC_ERROR: ZipError
        get() = Companion.WRONG_MAGIC_ERROR

    public override fun fromLe(): Zip64CDELocatorBlock {
        this.magic = Magic.fromLe(this.magic)
        this.diskWithCentralDirectory = fromLeUInt(this.diskWithCentralDirectory)
        this.endOfCentralDirectoryOffset = fromLeULong(this.endOfCentralDirectoryOffset)
        this.numberOfDisks = fromLeUInt(this.numberOfDisks)
        return this
    }

    public override fun toLe(): Zip64CDELocatorBlock {
        this.magic = Magic.toLe(this.magic)
        this.diskWithCentralDirectory = this.diskWithCentralDirectory.toLe()
        this.endOfCentralDirectoryOffset = this.endOfCentralDirectoryOffset.toLe()
        this.numberOfDisks = this.numberOfDisks.toLe()
        return this
    }

    public companion object {
        public val MAGIC: Magic = Magic.ZIP64_CENTRAL_DIRECTORY_END_LOCATOR_SIGNATURE

        public val WRONG_MAGIC_ERROR: ZipError = ZipError.InvalidArchive("Invalid zip64 locator digital signature header")
    }
}

public open class Zip64CentralDirectoryEndLocator(
    public var diskWithCentralDirectory: UInt,
    public var endOfCentralDirectoryOffset: ULong,
    public var numberOfDisks: UInt,
) {
    public open fun block(): Zip64CDELocatorBlock {
        val diskWithCentralDirectory = this.diskWithCentralDirectory
        val endOfCentralDirectoryOffset = this.endOfCentralDirectoryOffset
        val numberOfDisks = this.numberOfDisks
        return Zip64CDELocatorBlock(magic = Zip64CDELocatorBlock.MAGIC, diskWithCentralDirectory = diskWithCentralDirectory, endOfCentralDirectoryOffset = endOfCentralDirectoryOffset, numberOfDisks = numberOfDisks)
    }

    public open fun <T : Write<T>> write(writer: T): ZipResult<Unit> = this.block().write(writer)

    public companion object {
        public fun typeLayout(): TypeLayout<Zip64CentralDirectoryEndLocator> =
            object : TypeLayout<Zip64CentralDirectoryEndLocator> {
                override val alignBytes: Long = 8L
                override val sizeBytes: Long = 24L
                override fun readNative(addr: Long): Zip64CentralDirectoryEndLocator =
                    Zip64CentralDirectoryEndLocator(
                        (PrimitiveLayouts.U32).readNative(addr),
                        (PrimitiveLayouts.U64).readNative(addr + 8L),
                        (PrimitiveLayouts.U32).readNative(addr + 16L),
                    )
                override fun writeNative(addr: Long, value: Zip64CentralDirectoryEndLocator) {
                    (PrimitiveLayouts.U32).writeNative(addr, value.diskWithCentralDirectory)
                    (PrimitiveLayouts.U64).writeNative(addr + 8L, value.endOfCentralDirectoryOffset)
                    (PrimitiveLayouts.U32).writeNative(addr + 16L, value.numberOfDisks)
                }
                override fun readBytes(buf: ByteArray, offset: Int): Zip64CentralDirectoryEndLocator =
                    Zip64CentralDirectoryEndLocator(
                        (PrimitiveLayouts.U32).readBytes(buf, offset),
                        (PrimitiveLayouts.U64).readBytes(buf, offset + 8),
                        (PrimitiveLayouts.U32).readBytes(buf, offset + 16),
                    )
                override fun writeBytes(buf: ByteArray, offset: Int, value: Zip64CentralDirectoryEndLocator) {
                    (PrimitiveLayouts.U32).writeBytes(buf, offset, value.diskWithCentralDirectory)
                    (PrimitiveLayouts.U64).writeBytes(buf, offset + 8, value.endOfCentralDirectoryOffset)
                    (PrimitiveLayouts.U32).writeBytes(buf, offset + 16, value.numberOfDisks)
                }
            }

        public fun <T : Read<T>> parse(reader: T): ZipResult<Zip64CentralDirectoryEndLocator> {
            val structVal = when (val tryResult = Zip64CDELocatorBlock.parse(reader)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
            val diskWithCentralDirectory = structVal.diskWithCentralDirectory
            val endOfCentralDirectoryOffset = structVal.endOfCentralDirectoryOffset
            val numberOfDisks = structVal.numberOfDisks
            return Result.Ok(Zip64CentralDirectoryEndLocator(diskWithCentralDirectory = diskWithCentralDirectory, endOfCentralDirectoryOffset = endOfCentralDirectoryOffset, numberOfDisks = numberOfDisks))
        }
    }
}

public open class Zip64CDEBlock(
    internal var magic: Magic,
    public var recordSize: ULong,
    public var versionMadeBy: UShort,
    public var versionNeededToExtract: UShort,
    public var diskNumber: UInt,
    public var diskWithCentralDirectory: UInt,
    public var numberOfFilesOnThisDisk: ULong,
    public var numberOfFiles: ULong,
    public var centralDirectorySize: ULong,
    public var centralDirectoryOffset: ULong,
) : Pod<Zip64CDEBlock>, FixedSizeBlock<Zip64CDEBlock> {
    public open fun clone(): Zip64CDEBlock = Zip64CDEBlock(magic, recordSize, versionMadeBy, versionNeededToExtract, diskNumber, diskWithCentralDirectory, numberOfFilesOnThisDisk, numberOfFiles, centralDirectorySize, centralDirectoryOffset)

    public override val MAGIC: Magic
        get() = Companion.MAGIC

    public override fun magic(): Magic = this.magic

    public override val WRONG_MAGIC_ERROR: ZipError
        get() = Companion.WRONG_MAGIC_ERROR

    public override fun fromLe(): Zip64CDEBlock {
        this.magic = Magic.fromLe(this.magic)
        this.recordSize = fromLeULong(this.recordSize)
        this.versionMadeBy = fromLeUShort(this.versionMadeBy)
        this.versionNeededToExtract = fromLeUShort(this.versionNeededToExtract)
        this.diskNumber = fromLeUInt(this.diskNumber)
        this.diskWithCentralDirectory = fromLeUInt(this.diskWithCentralDirectory)
        this.numberOfFilesOnThisDisk = fromLeULong(this.numberOfFilesOnThisDisk)
        this.numberOfFiles = fromLeULong(this.numberOfFiles)
        this.centralDirectorySize = fromLeULong(this.centralDirectorySize)
        this.centralDirectoryOffset = fromLeULong(this.centralDirectoryOffset)
        return this
    }

    public override fun toLe(): Zip64CDEBlock {
        this.magic = Magic.toLe(this.magic)
        this.recordSize = this.recordSize.toLe()
        this.versionMadeBy = this.versionMadeBy.toLe()
        this.versionNeededToExtract = this.versionNeededToExtract.toLe()
        this.diskNumber = this.diskNumber.toLe()
        this.diskWithCentralDirectory = this.diskWithCentralDirectory.toLe()
        this.numberOfFilesOnThisDisk = this.numberOfFilesOnThisDisk.toLe()
        this.numberOfFiles = this.numberOfFiles.toLe()
        this.centralDirectorySize = this.centralDirectorySize.toLe()
        this.centralDirectoryOffset = this.centralDirectoryOffset.toLe()
        return this
    }

    public companion object {
        public val MAGIC: Magic = Magic.ZIP64_CENTRAL_DIRECTORY_END_SIGNATURE

        public val WRONG_MAGIC_ERROR: ZipError = ZipError.InvalidArchive("Invalid digital signature header")
    }
}

public open class Zip64CentralDirectoryEnd(
    public var recordSize: ULong,
    public var versionMadeBy: UShort,
    public var versionNeededToExtract: UShort,
    public var diskNumber: UInt,
    public var diskWithCentralDirectory: UInt,
    public var numberOfFilesOnThisDisk: ULong,
    public var numberOfFiles: ULong,
    public var centralDirectorySize: ULong,
    public var centralDirectoryOffset: ULong,
    public var extensibleDataSector: List<UByte>,
) {
    public open fun intoBlockAndComment(): Pair<Zip64CDEBlock, List<UByte>> {
        val recordSize = this.recordSize
        val versionMadeBy = this.versionMadeBy
        val versionNeededToExtract = this.versionNeededToExtract
        val diskNumber = this.diskNumber
        val diskWithCentralDirectory = this.diskWithCentralDirectory
        val numberOfFilesOnThisDisk = this.numberOfFilesOnThisDisk
        val numberOfFiles = this.numberOfFiles
        val centralDirectorySize = this.centralDirectorySize
        val centralDirectoryOffset = this.centralDirectoryOffset
        val extensibleDataSector = this.extensibleDataSector
        return Pair(Zip64CDEBlock(magic = Zip64CDEBlock.MAGIC, recordSize = recordSize, versionMadeBy = versionMadeBy, versionNeededToExtract = versionNeededToExtract, diskNumber = diskNumber, diskWithCentralDirectory = diskWithCentralDirectory, numberOfFilesOnThisDisk = numberOfFilesOnThisDisk, numberOfFiles = numberOfFiles, centralDirectorySize = centralDirectorySize, centralDirectoryOffset = centralDirectoryOffset), extensibleDataSector)
    }

    public open fun <T : Write<T>> write(writer: T): ZipResult<Unit> {
        val (block, comment) = this.intoBlockAndComment()
        when (val tryResult = block.write(writer)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        when (val tryResult = writer.writeAll(comment)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
        return Result.Ok(Unit)
    }

    public companion object {
        public fun <T : Read<T>> parse(reader: T, maxSize: ULong): ZipResult<Zip64CentralDirectoryEnd> {
            val structVal = when (val tryResult = Zip64CDEBlock.parse(reader)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
            val recordSize = structVal.recordSize
            val versionMadeBy = structVal.versionMadeBy
            val versionNeededToExtract = structVal.versionNeededToExtract
            val diskNumber = structVal.diskNumber
            val diskWithCentralDirectory = structVal.diskWithCentralDirectory
            val numberOfFilesOnThisDisk = structVal.numberOfFilesOnThisDisk
            val numberOfFiles = structVal.numberOfFiles
            val centralDirectorySize = structVal.centralDirectorySize
            val centralDirectoryOffset = structVal.centralDirectoryOffset
            if (recordSize < 44uL) {
                return Result.Err(ZipError.InvalidArchive("Low EOCD64 record size"))
            } else if (recordSize.saturatingAdd(12uL) > maxSize) {
                return Result.Err(ZipError.InvalidArchive("EOCD64 extends beyond EOCD64 locator"))
            }
            val zipFileComment = Vec.fromElem(0u.toUByte(), recordSize.toInt() - 44).intoBoxedSlice()
            when (val tryResult = reader.readExact(zipFileComment)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            return Result.Ok(Zip64CentralDirectoryEnd(recordSize = recordSize, versionMadeBy = versionMadeBy, versionNeededToExtract = versionNeededToExtract, diskNumber = diskNumber, diskWithCentralDirectory = diskWithCentralDirectory, numberOfFilesOnThisDisk = numberOfFilesOnThisDisk, numberOfFiles = numberOfFiles, centralDirectorySize = centralDirectorySize, centralDirectoryOffset = centralDirectoryOffset, extensibleDataSector = zipFileComment))
        }
    }
}

public open class DataAndPosition<T>(
    public var data: T,
    public var position: ULong,
) {
    public companion object {
        public fun <T> typeLayout(typeLayoutT: TypeLayout<T>): TypeLayout<DataAndPosition<T>> =
            object : TypeLayout<DataAndPosition<T>> {
                override val alignBytes: Long = listOf(8L, typeLayoutT.alignBytes).max()
                private val off1: Long = alignUpBytes(typeLayoutT.sizeBytes, 8L)
                override val sizeBytes: Long = alignUpBytes((off1 + 8L), alignBytes)
                override fun readNative(addr: Long): DataAndPosition<T> =
                    DataAndPosition(
                        (typeLayoutT).readNative(addr),
                        (PrimitiveLayouts.U64).readNative(addr + off1),
                    )
                override fun writeNative(addr: Long, value: DataAndPosition<T>) {
                    (typeLayoutT).writeNative(addr, value.data)
                    (PrimitiveLayouts.U64).writeNative(addr + off1, value.position)
                }
                override fun readBytes(buf: ByteArray, offset: Int): DataAndPosition<T> =
                    DataAndPosition(
                        (typeLayoutT).readBytes(buf, offset),
                        (PrimitiveLayouts.U64).readBytes(buf, offset + off1.toInt()),
                    )
                override fun writeBytes(buf: ByteArray, offset: Int, value: DataAndPosition<T>) {
                    (typeLayoutT).writeBytes(buf, offset, value.data)
                    (PrimitiveLayouts.U64).writeBytes(buf, offset + off1.toInt(), value.position)
                }
            }

        public fun <T> from(value: Pair<T, ULong>): DataAndPosition<T> = DataAndPosition(data = value.first, position = value.second)
    }
}

public open class CentralDirectoryEndInfo internal constructor(
    eocdCtorArg: DataAndPosition<Zip32CentralDirectoryEnd>,
    eocd64CtorArg: DataAndPosition<Zip64CentralDirectoryEnd>?,
    public var archiveOffset: ULong,
) {
    public var eocd: DataAndPosition<Zip32CentralDirectoryEnd> = eocdCtorArg
        internal set

    public var eocd64: DataAndPosition<Zip64CentralDirectoryEnd>? = eocd64CtorArg
        internal set

    public companion object {
        public operator fun invoke(
            eocd: DataAndPosition<Zip32CentralDirectoryEnd>,
            eocd64: DataAndPosition<Zip64CentralDirectoryEnd>?,
            archiveOffset: ULong,
        ): CentralDirectoryEndInfo = CentralDirectoryEndInfo(
            eocdCtorArg = eocd,
            eocd64CtorArg = eocd64,
            archiveOffset = archiveOffset,
        )
    }
}

/**
 * Finds the EOCD and possibly the EOCD64 block and determines the archive offset.
 *
 * In the best case scenario (no prepended junk), this function will not backtrack
 * in the reader.
 */
public fun <R> findCentralDirectory(reader: R, archiveOffset: ArchiveOffset, endExclusive: ULong, fileLen: ULong): ZipResult<CentralDirectoryEndInfo> where R : Read<R>, R : Seek {
    val EOCD_SIG_BYTES: UByteArray = Magic.CENTRAL_DIRECTORY_END_SIGNATURE.toLeBytes()
    val EOCD64_SIG_BYTES: UByteArray = Magic.ZIP64_CENTRAL_DIRECTORY_END_SIGNATURE.toLeBytes()
    val CDFH_SIG_BYTES: UByteArray = Magic.CENTRAL_DIRECTORY_HEADER_SIGNATURE.toLeBytes()
    // Instantiate the mandatory finder
    val eocdFinder = MagicFinder.new<Backwards>(EOCD_SIG_BYTES.asList(), 0uL, endExclusive)
    var subfinder: OptimisticMagicFinder<Forward>? = null
    // Keep the last errors for cases of improper EOCD instances.
    var parsingError = null
    while (true) {
        val matchVal = when (val tryResult = eocdFinder.next(reader, { wArg0, wArg1 -> Backwards.scopeWindow(wArg0, wArg1) })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        if (matchVal == null) break
        val eocdOffset = matchVal
        // This was hidden inside a function to collect errors in a single place.
        // Once try blocks are stabilized, this can go away.
        fun <R> tryReadEocd64(reader1: R, locator64: Zip64CentralDirectoryEndLocator, expectedLength: ULong): ZipResult<Zip64CentralDirectoryEnd> where R : Read<R>, R : Seek {
            val z64 = when (val tryResult = Zip64CentralDirectoryEnd.parse(reader1, expectedLength)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
            // Consistency check: EOCD64 locator should agree with the EOCD64
            if (z64.diskWithCentralDirectory != locator64.diskWithCentralDirectory) {
                return Result.Err(ZipError.InvalidArchive("Invalid EOCD64: inconsistency with Locator data"))
            }
            // Consistency check: the EOCD64 must have the expected length
            if (z64.recordSize + 12uL != expectedLength) {
                return Result.Err(ZipError.InvalidArchive("Invalid EOCD64: inconsistent length"))
            }
            return Result.Ok(z64)
        }
        // Attempt to parse the EOCD block
        val eocd1 =
            run {
                val matchVal1 = Zip32CentralDirectoryEnd.parse(reader)
                when (matchVal1) { is Result.Ok -> {
                    val eocd = matchVal1.okValue()
                    eocd
                }; is Result.Err -> {
                    val e = matchVal1.errValue()
                    if (parsingError == null) {
                        parsingError = e
                    }
                    continue
                } }
            }
        // ! Relaxed (inequality) due to garbage-after-comment Python files
        // Consistency check: the EOCD comment must terminate before the end of file
        if (eocd1.zipFileComment.len().toULong() + eocdOffset + 22uL > fileLen) {
            parsingError = ZipError.InvalidArchive("Invalid EOCD comment length")
            continue
        }
        val zip64Metadata =
            if (eocd1.mayBeZip64()) {
                fun <ImplI> tryReadEocd64Locator(reader1: ImplI, eocdOffset1: ULong): ZipResult<Pair<ULong, Zip64CentralDirectoryEndLocator>> where ImplI : Read<ImplI>, ImplI : Seek {
                    if (eocdOffset1 < sizeOf<Zip64CDELocatorBlock>(typeLayoutT = UnresolvedTypeLayout<Zip64CDELocatorBlock>()).toULong()) {
                        return Result.Err(ZipError.InvalidArchive("EOCD64 Locator does not fit in file"))
                    }
                    val locator64Offset = eocdOffset1 - sizeOf<Zip64CDELocatorBlock>(typeLayoutT = UnresolvedTypeLayout<Zip64CDELocatorBlock>()).toULong()
                    when (val tryResult = reader1.seek(SeekFrom.Start(locator64Offset))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                    return Result.Ok(Pair(locator64Offset, when (val tryResult = Zip64CentralDirectoryEndLocator.parse(reader1)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }))
                }
                tryReadEocd64Locator(reader, eocdOffset).ok()
            } else {
                null
            }
        val (locator64Offset, locator64) = zip64Metadata ?: run {
            // Branch out for zip32
            val relativeCdOffset = eocd1.centralDirectoryOffset.toULong()
            // If the archive is empty, there is nothing more to be checked, the archive is correct.
            if (eocd1.numberOfFiles == 0) {
                return Result.Ok(CentralDirectoryEndInfo(eocd = Pair(eocd1, eocdOffset).into(), eocd64 = null, archiveOffset = eocdOffset.saturatingSub(relativeCdOffset)))
            }
            // Consistency check: the CD relative offset cannot be after the EOCD
            if (relativeCdOffset >= eocdOffset) {
                parsingError = ZipError.InvalidArchive("Invalid CDFH offset in EOCD")
                continue
            }
            // Attempt to find the first CDFH
            val subfinder1 =
                (subfinder ?: (OptimisticMagicFinder.newEmpty()).also { subfinder = it }).repurpose(CDFH_SIG_BYTES, Pair(relativeCdOffset, eocdOffset), when (archiveOffset) {
                    is ArchiveOffset.Known -> {
                        val (n) = archiveOffset
                        Pair(relativeCdOffset.saturatingAdd(n).min(eocdOffset.toULong()), true)
                    }
                    else -> Pair(relativeCdOffset, false)
                })
            // Consistency check: find the first CDFH
            when (val matchVal2 = when (val tryResult = subfinder1.next(reader)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }) {
                null -> {}
                else -> {
                    val cdOffset = matchVal2
                    // The first CDFH will define the archive offset
                    val archiveOffset1 = cdOffset - relativeCdOffset
                    return Result.Ok(CentralDirectoryEndInfo(eocd = Pair(eocd1, eocdOffset).into(), eocd64 = null, archiveOffset = archiveOffset1))
                }
            }
            parsingError = ZipError.InvalidArchive("No CDFH found")
            continue
        }
        // Consistency check: the EOCD64 offset must be before EOCD64 Locator offset * /
        if (locator64.endOfCentralDirectoryOffset >= locator64Offset) {
            parsingError = ZipError.InvalidArchive("Invalid EOCD64 Locator CD offset")
            continue
        }
        if (locator64.numberOfDisks > 1) {
            parsingError = ZipError.InvalidArchive("Multi-disk ZIP files are not supported")
            continue
        }
        // Attempt to find the EOCD64 with an initial guess
        val subfinder2 =
            (subfinder ?: (OptimisticMagicFinder.newEmpty()).also { subfinder = it }).repurpose(EOCD64_SIG_BYTES, Pair(locator64.endOfCentralDirectoryOffset, locator64Offset), when (archiveOffset) {
                is ArchiveOffset.Known -> {
                    val (n1) = archiveOffset
                    Pair((if (kmCompareValues(locator64.endOfCentralDirectoryOffset.saturatingAdd(n1), locator64Offset) <= 0) locator64.endOfCentralDirectoryOffset.saturatingAdd(n1) else locator64Offset), true)
                }
                else -> Pair(locator64.endOfCentralDirectoryOffset, false)
            })
        // Consistency check: Find the EOCD64
        var localError = null
        while (true) {
            val matchVal3 = when (val tryResult = subfinder2.next(reader)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            if (matchVal3 == null) break
            val eocd64Offset = matchVal3
            val archiveOffset2 = eocd64Offset - locator64.endOfCentralDirectoryOffset
            run {
                val matchVal4 = tryReadEocd64(reader, locator64, locator64Offset.saturatingSub(eocd64Offset))
                when (matchVal4) { is Result.Ok -> {
                    val eocd64 = matchVal4.okValue()
                    if (eocd64Offset < eocd64.numberOfFiles.saturatingMul(sizeOf<ZipCentralEntryBlock>(typeLayoutT = UnresolvedTypeLayout<ZipCentralEntryBlock>()).toULong()).saturatingAdd(eocd64.centralDirectoryOffset)) {
                        localError = ZipError.InvalidArchive("Invalid EOCD64: inconsistent number of files")
                        continue
                    }
                    return Result.Ok(CentralDirectoryEndInfo(eocd = Pair(eocd1, eocdOffset).into(), eocd64 = Pair(eocd64, eocd64Offset).into(), archiveOffset = archiveOffset2))
                }; is Result.Err -> {
                    val e1 = matchVal4.errValue()
                    localError = e1
                } }
            }
        }
        parsingError = run { val optRecv2 = localError; val optDefault2 = ZipError.InvalidArchive("Could not find EOCD64"); optRecv2 ?: optDefault2 }
    }
    return Result.Err(run { val optRecv3 = parsingError; val optDefault3 = ZipError.InvalidArchive("Could not find EOCD"); optRecv3 ?: optDefault3 })
}

public fun isDir(filename: String): Boolean = (filename.rustChars().lastOrNull()?.let({ c -> c == '/' || c == '\\' }) == true)
