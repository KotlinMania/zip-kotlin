// port-lint: source read.rs
@file:OptIn(ExperimentalUnsignedTypes::class)

package io.github.kotlinmania.zip.read

import io.github.kotlinmania.indexmap.IndexMap
import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.io.buffered.bufreader.BufReader
import io.github.kotlinmania.rustlang.alloc.io.copy.copy
import io.github.kotlinmania.rustlang.alloc.io.error.new
import io.github.kotlinmania.rustlang.alloc.io.read.Read
import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.alloc.string.fromUtf8String
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.withCapacity
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.cmp.max
import io.github.kotlinmania.rustlang.core.cmp.min
import io.github.kotlinmania.rustlang.core.io.cursor.Cursor
import io.github.kotlinmania.rustlang.core.io.error.Error
import io.github.kotlinmania.rustlang.core.io.error.ErrorKind
import io.github.kotlinmania.rustlang.core.io.seek.Seek
import io.github.kotlinmania.rustlang.core.io.seek.SeekFrom
import io.github.kotlinmania.rustlang.core.io.util.Take
import io.github.kotlinmania.rustlang.core.io.util.sink
import io.github.kotlinmania.rustlang.core.io.util.take
import io.github.kotlinmania.rustlang.core.iter.sources.repeat.repeat
import io.github.kotlinmania.rustlang.core.mem.PrimitiveLayouts
import io.github.kotlinmania.rustlang.core.mem.TypeLayout
import io.github.kotlinmania.rustlang.core.mem.UnresolvedTypeLayout
import io.github.kotlinmania.rustlang.core.mem.sizeOf
import io.github.kotlinmania.rustlang.core.num.checkedAdd
import io.github.kotlinmania.rustlang.core.num.checkedAddSigned
import io.github.kotlinmania.rustlang.core.num.checkedSub
import io.github.kotlinmania.rustlang.core.ptr.constptr.asRef
import io.github.kotlinmania.rustlang.core.ptr.constptr.len
import io.github.kotlinmania.rustlang.core.ptr.constptr.read
import io.github.kotlinmania.rustlang.core.ptr.nonnull.NonNull
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.asPtr
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.fromUtf8
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.rustlang.std.ffi.OsStr
import io.github.kotlinmania.rustlang.std.fs.File
import io.github.kotlinmania.rustlang.std.fs.createDirAll
import io.github.kotlinmania.rustlang.std.fs.metadata
import io.github.kotlinmania.rustlang.std.fs.readLink
import io.github.kotlinmania.rustlang.std.fs.setPermissions
import io.github.kotlinmania.rustlang.std.fs.symlinkMetadata
import io.github.kotlinmania.rustlang.std.os.unix.fs.PermissionsExt
import io.github.kotlinmania.rustlang.std.os.unix.fs.permissionsExtFromModePermissions
import io.github.kotlinmania.rustlang.std.os.windows.fs.symlinkDir
import io.github.kotlinmania.rustlang.std.os.windows.fs.symlinkFile
import io.github.kotlinmania.rustlang.std.path.Component
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.rustlang.std.sync.oncelock.OnceLock
import io.github.kotlinmania.rustlang.std.sys.fs.symlink
import io.github.kotlinmania.zip.compression.CompressionMethod
import io.github.kotlinmania.zip.compression.Decompressor
import io.github.kotlinmania.zip.crc32.Crc32Reader
import io.github.kotlinmania.zip.crc32.readToEnd
import io.github.kotlinmania.zip.crc32.readToString
import io.github.kotlinmania.zip.extrafields.ExtendedTimestamp
import io.github.kotlinmania.zip.extrafields.ExtraField
import io.github.kotlinmania.zip.extrafields.UnicodeExtraField
import io.github.kotlinmania.zip.extrafields.ntfs.Ntfs
import io.github.kotlinmania.zip.path.simplifiedComponents
import io.github.kotlinmania.zip.read.config.Config
import io.github.kotlinmania.zip.result.ZipError
import io.github.kotlinmania.zip.result.ZipError.InvalidArchive
import io.github.kotlinmania.zip.result.ZipError.InvalidPassword
import io.github.kotlinmania.zip.result.ZipResult
import io.github.kotlinmania.zip.spec.CentralDirectoryEndInfo
import io.github.kotlinmania.zip.spec.Magic
import io.github.kotlinmania.zip.spec.ZIP64_BYTES_THR
import io.github.kotlinmania.zip.spec.isDir
import io.github.kotlinmania.zip.types.AesMode
import io.github.kotlinmania.zip.types.AesVendorVersion
import io.github.kotlinmania.zip.types.DateTime
import io.github.kotlinmania.zip.types.S_IFLNK
import io.github.kotlinmania.zip.types.S_IFREG
import io.github.kotlinmania.zip.types.System
import io.github.kotlinmania.zip.types.ZipCentralEntryBlock
import io.github.kotlinmania.zip.types.ZipFileData
import io.github.kotlinmania.zip.types.ZipLocalEntryBlock
import io.github.kotlinmania.zip.write.FileOptions
import io.github.kotlinmania.zip.write.SimpleFileOptions
import io.github.kotlinmania.zip.zipcrypto.ZipCryptoReader
import io.github.kotlinmania.zip.zipcrypto.ZipCryptoReaderValid
import io.github.kotlinmania.zip.zipcrypto.ZipCryptoValidator
import io.github.kotlinmania.zip.zipcrypto.intoInner
import io.github.kotlinmania.zip.zipcrypto.read

// Types for reading ZIP archives

/**
 * Extract immutable data from `ZipArchive` to make it cheap to clone
 */
public open class Shared internal constructor(
    filesCtorArg: IndexMap<String, ZipFileData>,
    public var offset: ULong,
    public var dirStart: ULong,
    // This isn't yet used anywhere, but it is here for use cases in the future.
    public var config: Config,
    public var comment: List<UByte>,
    public var zip64Comment: List<UByte>?,
) {
    public var files: IndexMap<String, ZipFileData> = filesCtorArg
        internal set

    override fun toString(): String = "Shared(files=$files, offset=$offset, dirStart=$dirStart, config=$config, comment=$comment, zip64Comment=$zip64Comment)"

    public companion object {
        public operator fun invoke(
            files: IndexMap<String, ZipFileData>,
            offset: ULong,
            dirStart: ULong,
            config: Config,
            comment: List<UByte>,
            zip64Comment: List<UByte>?,
        ): Shared = Shared(
            filesCtorArg = files,
            offset = offset,
            dirStart = dirStart,
            config = config,
            comment = comment,
            zip64Comment = zip64Comment,
        )
    }
}

public open class SharedBuilder internal constructor(
    filesCtorArg: Vec<ZipFileData, Global>,
    public var offset: ULong,
    public var dirStart: ULong,
    // This isn't yet used anywhere, but it is here for use cases in the future.
    public var config: Config,
) {
    public var files: Vec<ZipFileData, Global> = filesCtorArg
        internal set

    override fun toString(): String = "SharedBuilder(files=$files, offset=$offset, dirStart=$dirStart, config=$config)"

    public open fun build(comment: List<UByte>, zip64Comment: List<UByte>?): Shared {
        val indexMap = IndexMap.withCapacity(this.files.len())
        this.files.forEach({ file ->
            indexMap.insert(file.fileName.clone(), file)
        })
        return Shared(files = indexMap, offset = this.offset, dirStart = this.dirStart, config = this.config, comment = comment, zip64Comment = zip64Comment)
    }

    public companion object {
        public operator fun invoke(
            files: Vec<ZipFileData, Global>,
            offset: ULong,
            dirStart: ULong,
            config: Config,
        ): SharedBuilder = SharedBuilder(
            filesCtorArg = files,
            offset = offset,
            dirStart = dirStart,
            config = config,
        )
    }
}

/**
 * ZIP archive reader
 *
 * At the moment, this type is cheap to clone if this is the case for the
 * reader it uses. However, this is not guaranteed by this crate and it may
 * change in the future.
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.alloc.io.bufread.BufRead
 * import io.github.kotlinmania.rustlang.alloc.io.copy.copy
 * import io.github.kotlinmania.rustlang.alloc.io.read.Read
 * import io.github.kotlinmania.rustlang.core.result.Result
 * import io.github.kotlinmania.rustlang.std.io.Seek
 * import io.github.kotlinmania.rustlang.std.io.Write
 * import io.github.kotlinmania.rustlang.std.io.stdout
 * import zip.HasZipMetadata
 * import zip.ZipArchive
 * import zip.result.ZipResult
 *
 * fun <ImplI> listZipContents(reader: ImplI): ZipResult<Unit> where ImplI : Read<ImplI>, ImplI : Seek {
 *     var zip = when (val tryResult = ZipArchive.new(reader)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
 *     for (i in 0 until zip.len()) {
 *         var file = when (val tryResult = zip.byIndex(i)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
 *         println("Filename: ${file.name()}")
 *         when (val tryResult = copy(file, stdout())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
 *     }
 *     return Result.Ok(Unit)
 * }
 * return Result.Ok(Unit)
 * ```
 */
public open class ZipArchive<R>(
    public var reader: R,
    public var shared: Shared,
) {
    public open fun clone(): ZipArchive<R> = ZipArchive(reader, shared)

    override fun toString(): String = "ZipArchive(reader=$reader, shared=$shared)"

    public companion object
}

public sealed class CryptoReader : Read<CryptoReader> {
    public class Plaintext internal constructor(valueCtorArg: Take<Read<*>>) : CryptoReader() {
        public var value: Take<Read<*>> = valueCtorArg
            internal set

        public operator fun component1(): Take<Read<*>> = this.value

        public fun copy(value: Take<Read<*>> = this.value): Plaintext = Plaintext(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Plaintext) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: Take<Read<*>>,
            ): Plaintext = Plaintext(
                valueCtorArg = value,
            )
        }
    }
    public class ZipCrypto internal constructor(valueCtorArg: ZipCryptoReaderValid<Take<Read<*>>>) : CryptoReader() {
        public var value: ZipCryptoReaderValid<Take<Read<*>>> = valueCtorArg
            internal set

        public operator fun component1(): ZipCryptoReaderValid<Take<Read<*>>> = this.value

        public fun copy(value: ZipCryptoReaderValid<Take<Read<*>>> = this.value): ZipCrypto = ZipCrypto(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ZipCrypto) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: ZipCryptoReaderValid<Take<Read<*>>>,
            ): ZipCrypto = ZipCrypto(
                valueCtorArg = value,
            )
        }
    }

    public override fun read(buf: MutableList<UByte>): Result<Int, Error> =
        when (this) {
            is CryptoReader.Plaintext -> {
                val (r) = this
                r.read(buf)
            }
            is CryptoReader.ZipCrypto -> {
                val (r1) = this
                r1.read(buf)
            }
        }

    public override fun readToEnd(buf: Vec<UByte, Global>): Result<Int, Error> =
        when (this) {
            is CryptoReader.Plaintext -> {
                val (r) = this
                r.readToEnd(buf)
            }
            is CryptoReader.ZipCrypto -> {
                val (r1) = this
                r1.readToEnd(buf)
            }
        }

    public override fun readToString(buf: RustAllocString): Result<Int, Error> =
        when (this) {
            is CryptoReader.Plaintext -> {
                val (r) = this
                r.readToString(buf)
            }
            is CryptoReader.ZipCrypto -> {
                val (r1) = this
                r1.readToString(buf)
            }
        }

    /**
     * Consumes this decoder, returning the underlying reader.
     */
    public open fun intoInner(): Take<Read<*>> =
        when (this) {
            is CryptoReader.Plaintext -> {
                val (r) = this
                r
            }
            is CryptoReader.ZipCrypto -> {
                val (r1) = this
                r1.intoInner()
            }
        }

    /**
     * Returns `true` if the data is encrypted using AE2.
     */
    public open fun isAe2Encrypted(): Boolean = false
}

internal fun <T> invalidState(): Result<T, Error> = Result.Err<T, Error>(Error.new(ErrorKind.Other, "ZipFileReader was in an invalid state"))

public sealed class ZipFileReader : Read<ZipFileReader> {
    public data object NoReader : ZipFileReader()
    public class Raw internal constructor(valueCtorArg: Take<Read<*>>) : ZipFileReader() {
        public var value: Take<Read<*>> = valueCtorArg
            internal set

        public operator fun component1(): Take<Read<*>> = this.value

        public fun copy(value: Take<Read<*>> = this.value): Raw = Raw(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Raw) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: Take<Read<*>>,
            ): Raw = Raw(
                valueCtorArg = value,
            )
        }
    }
    public class Compressed internal constructor(valueCtorArg: Crc32Reader<Decompressor<BufReader<CryptoReader>>>) : ZipFileReader() {
        public var value: Crc32Reader<Decompressor<BufReader<CryptoReader>>> = valueCtorArg
            internal set

        public operator fun component1(): Crc32Reader<Decompressor<BufReader<CryptoReader>>> = this.value

        public fun copy(value: Crc32Reader<Decompressor<BufReader<CryptoReader>>> = this.value): Compressed = Compressed(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Compressed) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: Crc32Reader<Decompressor<BufReader<CryptoReader>>>,
            ): Compressed = Compressed(
                valueCtorArg = value,
            )
        }
    }

    public override fun read(buf: MutableList<UByte>): Result<Int, Error> =
        when (this) {
            ZipFileReader.NoReader -> invalidState()
            is ZipFileReader.Raw -> {
                val (r) = this
                r.read(buf)
            }
            is ZipFileReader.Compressed -> {
                val (r1) = this
                r1.read(buf)
            }
        }

    public override fun readExact(buf: MutableList<UByte>): Result<Unit, Error> =
        when (this) {
            ZipFileReader.NoReader -> invalidState()
            is ZipFileReader.Raw -> {
                val (r) = this
                r.readExact(buf)
            }
            is ZipFileReader.Compressed -> {
                val (r1) = this
                r1.readExact(buf)
            }
        }

    public override fun readToEnd(buf: Vec<UByte, Global>): Result<Int, Error> =
        when (this) {
            ZipFileReader.NoReader -> invalidState()
            is ZipFileReader.Raw -> {
                val (r) = this
                r.readToEnd(buf)
            }
            is ZipFileReader.Compressed -> {
                val (r1) = this
                r1.readToEnd(buf)
            }
        }

    public override fun readToString(buf: RustAllocString): Result<Int, Error> =
        when (this) {
            ZipFileReader.NoReader -> invalidState()
            is ZipFileReader.Raw -> {
                val (r) = this
                r.readToString(buf)
            }
            is ZipFileReader.Compressed -> {
                val (r1) = this
                r1.readToString(buf)
            }
        }

    public open fun intoInner(): Result<Take<Read<*>>, Error> =
        when (this) {
            ZipFileReader.NoReader -> invalidState()
            is ZipFileReader.Raw -> {
                val (r) = this
                Result.Ok<Take<Read<*>>, Error>(r)
            }
            is ZipFileReader.Compressed -> {
                val (r1) = this
                Result.Ok<Take<Read<*>>, Error>(r1.intoInner().intoInner().intoInner().intoInner())
            }
        }
}

/**
 * A struct for reading a zip file
 */
public open class ZipFile(
    public var data: ZipFileData,
    public var reader: ZipFileReader,
) : HasZipMetadata, Read<ZipFile>, AutoCloseable {
    override fun close() {
        this.drop()
    }

    /**
     * Methods for retrieving information on zip files
     */
    public open fun takeRawReader(): Result<Take<Read<*>>, Error> = (this.reader).also { this.reader = ZipFileReader.NoReader }.intoInner()

    /**
     * Get the version of the file
     */
    public open fun versionMadeBy(): Pair<UByte, UByte> = Pair(this.getMetadata().versionMadeBy / 10u.toUByte(), this.getMetadata().versionMadeBy % 10u.toUByte())

    /**
     * Get the name of the file
     *
     * # Warnings
     *
     * It is dangerous to use this name directly when extracting an archive.
     * It may contain an absolute path (`/ etc / shadow`), or break out of the
     * current directory (`.. / runtime`). Carelessly writing to these paths
     * allows an attacker to craft a ZIP archive that will overwrite critical
     * files.
     *
     * You can use the [ZipFile.enclosedName] method to validate the name
     * as a safe path.
     */
    public open fun name(): String = this.getMetadata().fileName

    /**
     * Get the name of the file, in the raw (internal) byte representation.
     *
     * The encoding of this data is currently undefined.
     */
    public open fun nameRaw(): List<UByte> = this.getMetadata().fileNameRaw

    /**
     * Get the name of the file in a sanitized form. It truncates the name to the first NULL byte,
     * removes a leading '/' and removes '..' parts.
     */
    public open fun sanitizedName(): PathBuf = this.mangledName()

    /**
     * Rewrite the path, ignoring any path components with special meaning.
     *
     * - Absolute paths are made relative
     * - [ParentDir]s are ignored
     * - Truncates the filename at a NULL byte
     *
     * This is appropriate if you need to be able to extract *something* from
     * any archive, but will easily misrepresent trivial paths like
     * `foo / .. / bar` as `foo / bar` (instead of `bar`). Because of this,
     * [ZipFile.enclosedName] is the better option in most scenarios.
     *
     * [ParentDir]: `PathBuf.Component.ParentDir`
     */
    public open fun mangledName(): PathBuf = this.getMetadata().fileNameSanitized()

    /**
     * Ensure the file path is safe to use as a [Path].
     *
     * - It can't contain NULL bytes
     * - It can't resolve to a path outside the current directory
     *   > `foo / .. / bar` is fine, `foo / .. / .. / bar` is not.
     * - It can't be an absolute path
     *
     * This will read well-formed ZIP files correctly, and is resistant
     * to path-based exploits. It is recommended over
     * [ZipFile.mangledName].
     */
    public open fun enclosedName(): PathBuf? = this.getMetadata().enclosedName()

    public open fun simplifiedComponents(): Vec<OsStr, Global>? = this.getMetadata().simplifiedComponents()

    /**
     * Prepare the path for extraction by creating necessary missing directories and checking for symlinks to be contained within the base path.
     *
     * `basePath` parameter is assumed to be canonicalized.
     */
    public open fun safePreparePath(basePath: Path, outpath: PathBuf, rootDir: Pair<Vec<OsStr, Global>, RootDirFilter>?): ZipResult<Unit> {
        val components = when (val tryResult = run { val optRecv0 = this.simplifiedComponents(); val optErr0 = InvalidArchive("Invalid file path"); if (optRecv0 != null) Result.Ok(optRecv0) else Result.Err(optErr0) }) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
        val components2 =
            when (rootDir) {
                null -> (components).asSlice()
                else -> {
                    val rootDir1 = rootDir.first
                    val filter = rootDir.second
                    when (val matchVal = components.stripPrefix(rootDir1)) {
                        // In this case, we expect that the file was not in the root
                        // directory, but was filtered out when searching for the
                        // root directory.
                        null -> {
                            // We could technically find ourselves at this code
                            // path if the user provides an unstable or
                            // non-deterministic `filter` function.
                            //
                            // If debug assertions are on, we should panic here.
                            // Otherwise, the safest thing to do here is to just
                            // extract as-is.
                            check(!filter(PathBuf.fromIter(ArrayDeque(components.asSlice())))) { "Root directory filter should not match at this point" }
                            // Extract as-is.
                            (components).asSlice()
                        }
                        else -> {
                            val components1 = matchVal
                            components1
                        }
                    }
                }
            }
        val componentsLen = components2.len()
        for ((isLast, component) in ArrayDeque((ArrayDeque(components2.asSlice()).mapIndexed { index, item -> Pair(index, item) }).map({ (i, c) -> Pair(i == componentsLen - 1, c) }))) {
            // we can skip the target directory itself because the base path is assumed to be "trusted" (if the user say extract to a symlink we can follow it)
            outpath.push(component)
            // check if the path is a symlink, the target must be _inherently_ within the directory
            for (limit in ArrayDeque((0u until 5u.toUByte()).reversed().toList())) {
                val meta1 =
                    run {
                        val matchVal1 = symlinkMetadata(outpath)
                        when {
                            matchVal1 is Result.Ok -> {
                                val meta = matchVal1.okValue()
                                meta
                            }
                            matchVal1 is Result.Err && matchVal1.errValue().kind() == ErrorKind.NotFound -> {
                                if (!isLast) {
                                    when (val tryResult = makeWritableDirAll(outpath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                                }
                                break
                            }
                            matchVal1 is Result.Err -> {
                                val e = matchVal1.errValue()
                                return Result.Err(e.into())
                            }
                            else -> error("unreachable")
                        }
                    }
                if (!meta1.isSymlink()) {
                    break
                }
                if (limit == 0) {
                    return Result.Err(InvalidArchive("Extraction followed a symlink too deep"))
                }
                // note that we cannot accept links that do not inherently resolve to a path inside the directory to prevent:
                // - disclosure of unrelated path exists (no check for a path exist and then ../ out)
                // - issues with file-system specific path resolution (case sensitivity, etc)
                val target = when (val tryResult = readLink(outpath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                if (!when (val tryResult = run { val optRecv1 = simplifiedComponents(target); val optErr1 = InvalidArchive("Invalid symlink target path"); if (optRecv1 != null) Result.Ok(optRecv1) else Result.Err(optErr1) }) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }.startsWith(when (val tryResult = run { val optRecv2 = simplifiedComponents(basePath); val optErr2 = InvalidArchive("Invalid base path"); if (optRecv2 != null) Result.Ok(optRecv2) else Result.Err(optErr2) }) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) })) {
                    val isAbsoluteEnclosed =
                        (basePath.components().map({ it }).chain(listOf(null)).zip(target.components().map({ it }).chain(repeat(null)))).all({ (a, b) -> run {
                            val matchVal2 = Pair(a, b)
                            when {
                                // both components are normal
                                matchVal2.first != null && matchVal2.first is Component.Normal && matchVal2.second != null && matchVal2.second is Component.Normal -> {
                                    val (a1) = matchVal2.first!! as Component.Normal
                                    val (b1) = matchVal2.second!! as Component.Normal
                                    a1 == b1
                                }
                                // both components consumed fully
                                matchVal2.first == null && matchVal2.second == null -> true
                                // target consumed fully but base path is not
                                matchVal2.first != null && matchVal2.second == null -> false
                                // base path consumed fully but target is not (and normal)
                                matchVal2.first == null && (matchVal2.second != null && (matchVal2.second == Component.CurDir || matchVal2.second is Component.Normal)) -> true
                                else -> false
                            }
                        } })
                    if (!isAbsoluteEnclosed) {
                        return Result.Err(InvalidArchive("Symlink is not inherently safe"))
                    }
                }
                outpath.push(target)
            }
        }
        return Result.Ok(Unit)
    }

    /**
     * Get the comment of the file
     */
    public open fun comment(): String = this.getMetadata().fileComment

    /**
     * Get the compression method used to store the file
     */
    public open fun compression(): CompressionMethod = this.getMetadata().compressionMethod

    /**
     * Get if the files is encrypted or not
     */
    public open fun encrypted(): Boolean = this.data.encrypted

    /**
     * Get the size of the file, in bytes, in the archive
     */
    public open fun compressedSize(): ULong = this.getMetadata().compressedSize

    /**
     * Get the size of the file, in bytes, when uncompressed
     */
    public open fun size(): ULong = this.getMetadata().uncompressedSize

    /**
     * Get the time the file was last modified
     */
    public open fun lastModified(): DateTime? = this.data.lastModifiedTime

    /**
     * Returns whether the file is actually a directory
     */
    public open fun isDir(): Boolean = isDir(this.name())

    /**
     * Returns whether the file is actually a symbolic link
     */
    public open fun isSymlink(): Boolean = (this.unixMode()?.let({ mode -> mode and S_IFLNK == S_IFLNK }) == true)

    /**
     * Returns whether the file is a normal file (i.e. not a directory or symlink)
     */
    public open fun isFile(): Boolean = !this.isDir() && !this.isSymlink()

    /**
     * Get unix mode for the file
     */
    public open fun unixMode(): UInt? = this.getMetadata().unixMode()

    /**
     * Get the CRC32 hash of the original file
     */
    public open fun crc32(): UInt = this.getMetadata().crc32

    /**
     * Get the extra data of the zip header for this file
     */
    public open fun extraData(): List<UByte>? = this.getMetadata().extraField?.let({ v -> v.deref().deref() })

    /**
     * Get the starting offset of the data of the compressed file
     */
    public open fun dataStart(): ULong = this.data.dataStart.get()!!

    /**
     * Get the starting offset of the zip header for this file
     */
    public open fun headerStart(): ULong = this.getMetadata().headerStart

    /**
     * Get the starting offset of the zip header in the central directory for this file
     */
    public open fun centralHeaderStart(): ULong = this.getMetadata().centralHeaderStart

    /**
     * Get the [SimpleFileOptions] that would be used to write this file to
     * a new zip archive.
     */
    public open fun options(): SimpleFileOptions {
        val options = FileOptions.default().largeFile(this.compressedSize().max(this.size()) > ZIP64_BYTES_THR).compressionMethod(this.compression()).unixPermissions((this.unixMode() ?: 420u) or S_IFREG).lastModifiedTime((this.lastModified().filter({ m -> m.isValid() }) ?: DateTime.defaultForWrite()))
        options.normalize()
        return options
    }

    /**
     * Methods for retrieving information on zip files
     */
    /**
     * iterate through all extra fields
     */
    public open fun extraDataFields(): Iterator<ExtraField> = ArrayDeque(this.data.extraFields.asSlice()).iterator()

    public override fun getMetadata(): ZipFileData = this.data.asRef()

    public override fun read(buf: MutableList<UByte>): Result<Int, Error> = this.reader.read(buf)

    public override fun readExact(buf: MutableList<UByte>): Result<Unit, Error> = this.reader.readExact(buf)

    public override fun readToEnd(buf: Vec<UByte, Global>): Result<Int, Error> = this.reader.readToEnd(buf)

    public override fun readToString(buf: RustAllocString): Result<Int, Error> = this.reader.readToString(buf)

    public open fun drop() {
        // self.data is Owned, this reader is constructed by a streaming reader.
        // In this case, we want to exhaust the reader so that the next file is accessible.
        when (val matchVal = this.data) {
            is Cow.Owned -> {
                // Get the inner `Take` reader so all decryption, decompression and CRC calculation is skipped.
                when (val matchVal1 = this.takeRawReader()) {
                    is Result.Ok -> {
                        val inner = matchVal1.okValue()
                        copy(NonNull.from(inner).asPtr().asConstPtr(), sink())
                    }
                    else -> {}
                }
            }
            else -> {}
        }
    }

    public companion object
}

/**
 * A struct for reading and seeking a zip file
 */
public open class ZipFileSeek<R>(
    public var data: ZipFileData,
    public var reader: ZipFileSeekReader<R>,
) : HasZipMetadata {
    public override fun getMetadata(): ZipFileData = this.data.asRef()

    public companion object
}

public sealed class ZipFileSeekReader<R> {
    public data class Raw<R>(public var value: SeekableTake<R>) : ZipFileSeekReader<R>()
}

public open class SeekableTake<R>(
    public var inner: R,
    public var innerStartingOffset: ULong,
    public var length: ULong,
    public var currentOffset: ULong,
) {
    public companion object {
        public fun <R : Seek> new(inner: R, length: ULong): Result<SeekableTake<R>, Error> {
            val innerStartingOffset = when (val tryResult = inner.streamPosition()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<SeekableTake<R>, Error>(tryResult.errValue()) }
            return Result.Ok<SeekableTake<R>, Error>(SeekableTake(inner = inner, innerStartingOffset = innerStartingOffset, length = length, currentOffset = 0uL))
        }
    }
}

public fun <R : Seek> SeekableTake<R>.seek(pos: SeekFrom): Result<ULong, Error> {
    val offset3 =
        when (pos) {
            is SeekFrom.Start -> {
                val (offset) = pos
                offset
            }
            is SeekFrom.End -> {
                val (offset1) = pos
                this.length.checkedAddSigned(offset1)
            }
            is SeekFrom.Current -> {
                val (offset2) = pos
                this.currentOffset.checkedAddSigned(offset2)
            }
        }
    return when (offset3) {
        null -> Result.Err<ULong, Error>(Error.new(ErrorKind.InvalidInput, "invalid seek to a negative or overflowing position"))
        else -> {
            val offset4 = offset3
            val clampedOffset = min(this.length, offset4)
            val newInnerOffset = when (val tryResult = this.inner.seek(SeekFrom.Start(this.innerStartingOffset + clampedOffset))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<ULong, Error>(tryResult.errValue()) }
            this.currentOffset = newInnerOffset - this.innerStartingOffset
            Result.Ok<ULong, Error>(newInnerOffset)
        }
    }
}

public fun <R : Read<R>> SeekableTake<R>.read(buf: MutableList<UByte>): Result<Int, Error> {
    val written = when (val tryResult = this.inner.take(this.length - this.currentOffset).read(buf)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Int, Error>(tryResult.errValue()) }
    this.currentOffset += written.toULong()
    return Result.Ok<Int, Error>(written)
}

public fun makeWritableDirAll(outpath: Path): Result<Unit, ZipError> {
    when (val tryResult = createDirAll(outpath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, ZipError>(tryResult.errValue()) }
    run {
        when (val tryResult = setPermissions(outpath, permissionsExtFromModePermissions(448 or when (val tryResult = metadata(outpath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, ZipError>(tryResult.errValue()) }.permissions().mode()))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, ZipError>(tryResult.errValue()) }
    }
    return Result.Ok<Unit, ZipError>(Unit)
}

public fun <ImplI> findContent(data: ZipFileData, reader: ImplI): ZipResult<Take<Read<*>>> where ImplI : Read<ImplI>, ImplI : Seek {
    // Note: use .getOrTryInit() once stabilized to provide a closure returning a Result!
    val dataStart1 =
        when (val matchVal = data.dataStart.get()) {
            null -> when (val tryResult = findDataStart(data, reader)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            else -> {
                val dataStart = matchVal
                dataStart
            }
        }
    when (val tryResult = reader.seek(SeekFrom.Start(dataStart1))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    return Result.Ok((((reader as Any?) as Read<*>)).take(data.compressedSize))
}

internal fun <R> findContentSeek(data: ZipFileData, reader: R): ZipResult<SeekableTake<R>> where R : Read<R>, R : Seek {
    // Parse local header
    val dataStart = when (val tryResult = findDataStart(data, reader)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    when (val tryResult = reader.seek(SeekFrom.Start(dataStart))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    // Explicit Ok and ? are needed to convert io.Error to ZipError
    return Result.Ok(when (val tryResult = SeekableTake.new(reader, data.compressedSize)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) })
}

internal fun <ImplI> findDataStart(data: ZipFileData, reader: ImplI): Result<ULong, ZipError> where ImplI : Read<ImplI>, ImplI : Seek {
    // Go to start of data.
    when (val tryResult = reader.seek(SeekFrom.Start(data.headerStart))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<ULong, ZipError>(tryResult.errValue()) }
    // Parse static-sized fields and check the magic value.
    val block = when (val tryResult = ZipLocalEntryBlock.parse(reader)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<ULong, ZipError>((tryResult.errValue() as ZipError)); else -> error("Unexpected Result variant: $tryResult") }
    // Calculate the end of the local header from the fields we just parsed.
    val variableFieldsLen = block.fileNameLength.toULong() + block.extraFieldLength.toULong()
    val dataStart = data.headerStart + sizeOf<ZipLocalEntryBlock>(typeLayoutT = UnresolvedTypeLayout<ZipLocalEntryBlock>()).toULong() + variableFieldsLen
    // Set the value so we don't have to read it again.
    run {
        val matchVal = data.dataStart.set(dataStart)
        when (matchVal) { is Result.Ok -> {
            Unit
        }; is Result.Err -> {
            check(data.dataStart.get()!! == dataStart)
        } }
    }
    return Result.Ok<ULong, ZipError>(dataStart)
}

public fun makeCryptoReader(data: ZipFileData, reader: Take<Read<*>>, password: List<UByte>?, aesInfo: Triple<AesMode, AesVendorVersion, CompressionMethod>?): ZipResult<CryptoReader> {
    when (val matchVal = data.compressionMethod) {
        is CompressionMethod.Unsupported -> {
            return unsupportedZipError("Compression method not supported")
        }
        else -> {}
    }
    val reader1 =
        run {
            val matchVal1 = Pair(password, aesInfo)
            when {
                matchVal1.first != null && matchVal1.second != null -> {
                    return Result.Err(ZipError.UnsupportedArchive("AES encrypted files cannot be decrypted without the aes-crypto feature."))
                }
                matchVal1.first != null && matchVal1.second == null -> {
                    val password1 = matchVal1.first!!
                    var lastModifiedTime = data.lastModifiedTime
                    if (!data.usingDataDescriptor) {
                        lastModifiedTime = null
                    }
                    val validator =
                        if (lastModifiedTime != null) {
                            val lastModifiedTime1 = lastModifiedTime
                            ZipCryptoValidator.InfoZipMsdosTime(lastModifiedTime1.timepart())
                        } else {
                            ZipCryptoValidator.PkzipCrc32(data.crc32)
                        }
                    CryptoReader.ZipCrypto(when (val tryResult = ZipCryptoReader.new(reader, password1).validate(validator)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) })
                }
                matchVal1.first == null && matchVal1.second != null -> { return Result.Err(InvalidPassword) }
                else -> CryptoReader.Plaintext(reader)
            }
        }
    return Result.Ok(reader1)
}

public fun makeReader(compressionMethod: CompressionMethod, crc32: UInt, reader: CryptoReader): ZipResult<ZipFileReader> {
    val ae2Encrypted = reader.isAe2Encrypted()
    return Result.Ok(ZipFileReader.Compressed(Crc32Reader.new(when (val tryResult = Decompressor.new(BufReader.new(reader), compressionMethod)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }, crc32, ae2Encrypted)))
}

public fun <T> makeSymlink(outpath: Path, target: List<UByte>, existingFiles: IndexMap<String, T>): ZipResult<Unit> {
    val targetStr = when (val tryResult = fromUtf8(target)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(ZipError.InvalidArchive("Invalid UTF-8 as symlink target")) }
    run {
        val output = File.create(outpath)
        when (val tryResult = when (val tryResult = output) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }.writeAll(target)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    }
    run {
        when (val tryResult = symlink(Path.new(targetStr), outpath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    }
    run {
        val target1 = Path.new(OsStr.new(targetStr))
        val targetIsDirFromArchive = existingFiles.containsKey(targetStr) && isDir(targetStr)
        val targetIsDir =
            if (targetIsDirFromArchive) {
                true
            } else when (val matchVal = metadata(target1)) {
                is Result.Ok -> {
                    val meta = matchVal.okValue()
                    meta.isDir()
                }
                else -> {
                    false
                }
            }
        if (targetIsDir) {
            when (val tryResult = symlinkDir(target1, outpath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
        } else {
            when (val tryResult = symlinkFile(target1, outpath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
        }
    }
    return Result.Ok(Unit)
}

public open class CentralDirectoryInfo(
    public var archiveOffset: ULong,
    public var directoryStart: ULong,
    public var numberOfFiles: Int,
    public var diskNumber: UInt,
    public var diskWithCentralDirectory: UInt,
) {
    override fun toString(): String = "CentralDirectoryInfo(archiveOffset=$archiveOffset, directoryStart=$directoryStart, numberOfFiles=$numberOfFiles, diskNumber=$diskNumber, diskWithCentralDirectory=$diskWithCentralDirectory)"

    public companion object {
        public fun typeLayout(): TypeLayout<CentralDirectoryInfo> =
            object : TypeLayout<CentralDirectoryInfo> {
                override val alignBytes: Long = 8L
                override val sizeBytes: Long = 32L
                override fun readNative(addr: Long): CentralDirectoryInfo =
                    CentralDirectoryInfo(
                        (PrimitiveLayouts.U64).readNative(addr),
                        (PrimitiveLayouts.U64).readNative(addr + 8L),
                        (PrimitiveLayouts.USIZE32).readNative(addr + 16L),
                        (PrimitiveLayouts.U32).readNative(addr + 20L),
                        (PrimitiveLayouts.U32).readNative(addr + 24L),
                    )
                override fun writeNative(addr: Long, value: CentralDirectoryInfo) {
                    (PrimitiveLayouts.U64).writeNative(addr, value.archiveOffset)
                    (PrimitiveLayouts.U64).writeNative(addr + 8L, value.directoryStart)
                    (PrimitiveLayouts.USIZE32).writeNative(addr + 16L, value.numberOfFiles)
                    (PrimitiveLayouts.U32).writeNative(addr + 20L, value.diskNumber)
                    (PrimitiveLayouts.U32).writeNative(addr + 24L, value.diskWithCentralDirectory)
                }
                override fun readBytes(buf: ByteArray, offset: Int): CentralDirectoryInfo =
                    CentralDirectoryInfo(
                        (PrimitiveLayouts.U64).readBytes(buf, offset),
                        (PrimitiveLayouts.U64).readBytes(buf, offset + 8),
                        (PrimitiveLayouts.USIZE32).readBytes(buf, offset + 16),
                        (PrimitiveLayouts.U32).readBytes(buf, offset + 20),
                        (PrimitiveLayouts.U32).readBytes(buf, offset + 24),
                    )
                override fun writeBytes(buf: ByteArray, offset: Int, value: CentralDirectoryInfo) {
                    (PrimitiveLayouts.U64).writeBytes(buf, offset, value.archiveOffset)
                    (PrimitiveLayouts.U64).writeBytes(buf, offset + 8, value.directoryStart)
                    (PrimitiveLayouts.USIZE32).writeBytes(buf, offset + 16, value.numberOfFiles)
                    (PrimitiveLayouts.U32).writeBytes(buf, offset + 20, value.diskNumber)
                    (PrimitiveLayouts.U32).writeBytes(buf, offset + 24, value.diskWithCentralDirectory)
                }
            }

        public fun tryFrom(value: CentralDirectoryEndInfo): Result<CentralDirectoryInfo, ZipError> {
            val tupleVal = when (val matchVal = value.eocd64) {
                else -> {
                    val eocd64 = matchVal.data
                    if (eocd64.numberOfFilesOnThisDisk > eocd64.numberOfFiles) {
                        return Result.Err<CentralDirectoryInfo, ZipError>(InvalidArchive("ZIP64 footer indicates more files on this disk than in the whole archive"))
                    } else if (eocd64.versionNeededToExtract > eocd64.versionMadeBy) {
                        return Result.Err<CentralDirectoryInfo, ZipError>(InvalidArchive("ZIP64 footer indicates a new version is needed to extract this archive than the version that wrote it"))
                    }
                    listOf(eocd64.centralDirectoryOffset, eocd64.numberOfFiles.toInt(), eocd64.diskNumber, eocd64.diskWithCentralDirectory)
                }
                else -> listOf(value.eocd.data.centralDirectoryOffset.toULong(), value.eocd.data.numberOfFilesOnThisDisk.toInt(), value.eocd.data.diskNumber.toUInt(), value.eocd.data.diskWithCentralDirectory.toUInt())
            }
            val relativeCdOffset = tupleVal[0]
            val numberOfFiles = tupleVal[1]
            val diskNumber = tupleVal[2]
            val diskWithCentralDirectory = tupleVal[3]
            val directoryStart = when (val tryResult = run { val optRecv3 = relativeCdOffset.checkedAdd(value.archiveOffset); val optErr3 = InvalidArchive("Invalid central directory size or offset"); if (optRecv3 != null) Result.Ok<CentralDirectoryInfo, ZipError>(optRecv3) else Result.Err<CentralDirectoryInfo, ZipError>(optErr3) }) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<CentralDirectoryInfo, ZipError>(tryResult.errValue()) }
            return Result.Ok<CentralDirectoryInfo, ZipError>(CentralDirectoryInfo(archiveOffset = value.archiveOffset, directoryStart = directoryStart, numberOfFiles = numberOfFiles, diskNumber = diskNumber, diskWithCentralDirectory = diskWithCentralDirectory))
        }
    }
}

internal fun <T> unsupportedZipError(detail: String): ZipResult<T> = Result.Err(ZipError.UnsupportedArchive(detail))

/**
 * Parse a central directory entry to collect the information for the file.
 */
public fun <R> centralHeaderToZipFile(reader: R, centralDirectory: CentralDirectoryInfo): ZipResult<ZipFileData> where R : Read<R>, R : Seek {
    val centralHeaderStart = when (val tryResult = reader.streamPosition()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    // Parse central header
    val block = when (val tryResult = ZipCentralEntryBlock.parse(reader)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
    val file = when (val tryResult = centralHeaderToZipFileInner(reader, centralDirectory.archiveOffset, centralHeaderStart, block)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
    val centralHeaderEnd = when (val tryResult = reader.streamPosition()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    if (file.headerStart >= centralDirectory.directoryStart) {
        return Result.Err(InvalidArchive("A local file entry can't start after the central directory"))
    }
    val dataStart = when (val tryResult = findDataStart(file, reader)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    if (dataStart > centralDirectory.directoryStart) {
        return Result.Err(InvalidArchive("File data can't start after the central directory"))
    }
    when (val tryResult = reader.seek(SeekFrom.Start(centralHeaderEnd))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    return Result.Ok(file)
}

internal fun <R : Read<R>> readVariableLengthByteField(reader: R, len: Int): Result<List<UByte>, Error> {
    val data = Vec.fromElem(0, len).intoBoxedSlice()
    when (val tryResult = reader.readExact(data)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<List<UByte>, Error>(tryResult.errValue()) }
    return Result.Ok<List<UByte>, Error>(data)
}

/**
 * Parse a central directory entry to collect the information for the file.
 */
internal fun <R : Read<R>> centralHeaderToZipFileInner(reader: R, archiveOffset: ULong, centralHeaderStart: ULong, block: ZipCentralEntryBlock): ZipResult<ZipFileData> {
    val versionMadeBy = block.versionMadeBy
    val flags = block.flags
    val compressionMethod = block.compressionMethod
    val lastModTime = block.lastModTime
    val lastModDate = block.lastModDate
    val crc32 = block.crc32
    val compressedSize = block.compressedSize
    val uncompressedSize = block.uncompressedSize
    val fileNameLength = block.fileNameLength
    val extraFieldLength = block.extraFieldLength
    val fileCommentLength = block.fileCommentLength
    val externalFileAttributes = block.externalFileAttributes
    val offset = block.offset
    val encrypted = flags and 1u.toUShort() == 1u.toUShort()
    val isUtf8 = flags and (((1u.toUShort()).toUInt() shl 11).toUShort()) != 0u.toUShort()
    val usingDataDescriptor = flags and (((1u.toUShort()).toUInt() shl 3).toUShort()) != 0u.toUShort()
    val fileNameRaw = when (val tryResult = readVariableLengthByteField(reader, fileNameLength.toInt())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    val extraField = when (val tryResult = readVariableLengthByteField(reader, extraFieldLength.toInt())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    val fileCommentRaw = when (val tryResult = readVariableLengthByteField(reader, fileCommentLength.toInt())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    val fileName: String =
        when (isUtf8) {
            true -> RustAllocString.fromUtf8Lossy(fileNameRaw).into()
            false -> fileNameRaw.clone().fromCp437()
        }
    val fileComment: String =
        when (isUtf8) {
            true -> RustAllocString.fromUtf8Lossy(fileCommentRaw).into()
            false -> fileCommentRaw.fromCp437()
        }
    // Construct the result
    val result = ZipFileData(system = System.from(((versionMadeBy.toUInt() shr 8).toUShort()).toUByte()), versionMadeBy = versionMadeBy.toUByte(), encrypted = encrypted, usingDataDescriptor = usingDataDescriptor, isUtf8 = isUtf8, compressionMethod = CompressionMethod.parseFromU16(compressionMethod), compressionLevel = null, lastModifiedTime = DateTime.tryFromMsdos(lastModDate, lastModTime).ok(), crc32 = crc32, compressedSize = compressedSize.toULong(), uncompressedSize = uncompressedSize.toULong(), fileName = fileName, fileNameRaw = fileNameRaw, extraField = Vec.from(extraField), centralExtraField = null, fileComment = fileComment, headerStart = offset.toULong(), extraDataStart = null, centralHeaderStart = centralHeaderStart, dataStart = OnceLock.new(), externalAttributes = externalFileAttributes, largeFile = false, aesMode = null, aesExtraDataStart = 0uL, extraFields = Vec.new())
    run {
        val matchVal = parseExtraField(result)
        when {
            matchVal is Result.Ok -> {
                val strippedExtraField = matchVal.okValue()
                result.extraField = strippedExtraField
            }
            matchVal is Result.Err && matchVal.errValue() is ZipError.Io -> {}
            matchVal is Result.Err -> {
                val e = matchVal.errValue()
                return Result.Err(e)
            }
            else -> error("unreachable")
        }
    }
    val aesEnabled = result.compressionMethod == CompressionMethod.Aes
    if (aesEnabled && result.aesMode == null) {
        return Result.Err(InvalidArchive("AES encryption without AES extra data field"))
    }
    // Account for shifted zip offsets.
    result.headerStart = when (val tryResult = run { val optRecv4 = result.headerStart.checkedAdd(archiveOffset); val optErr4 = InvalidArchive("Archive header is too large"); if (optRecv4 != null) Result.Ok(optRecv4) else Result.Err(optErr4) }) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    return Result.Ok(result)
}

public fun parseExtraField(file: ZipFileData): ZipResult<Vec<UByte, Global>?> {
    val extraField = file.extraField ?: return Result.Ok(null)
    val extraField1 = extraField.clone()
    var processedExtraField = extraField1.clone()
    val len = extraField1.len()
    val reader = Cursor.new(extraField1)
    // Note: codify this structure into Zip64ExtraFieldBlock fields!
    var position = reader.position().toInt()
    while ((position) < len) {
        val oldPosition = position
        val remove = when (val tryResult = parseSingleExtraField(file, reader, position.toULong(), false)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        position = reader.position().toInt()
        if (remove) {
            val remaining = len - (position - oldPosition)
            if (remaining == 0) {
                return Result.Ok(null)
            }
            val newExtraField = Vec.withCapacity(remaining)
            newExtraField.extendFromSlice(((extraField1).asSlice().subList(0, oldPosition)))
            newExtraField.extendFromSlice(((extraField1).asSlice().subList(position, (extraField1).len())))
            processedExtraField = newExtraField
        }
    }
    return Result.Ok(processedExtraField)
}

public fun <R : Read<R>> parseSingleExtraField(file: ZipFileData, reader: R, bytesAlreadyRead: ULong, disallowZip64: Boolean): ZipResult<Boolean> {
    val kind = when (val tryResult = reader.readU16Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    val len = when (val tryResult = reader.readU16Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    when (kind) {
        // Zip64 extended information extra field
        0x0001u.toUShort() -> {
            if (disallowZip64) {
                return Result.Err(InvalidArchive("Can't write a custom field using the ZIP64 ID"))
            }
            file.largeFile = true
            var consumedLen = 0
            if (len >= 24u.toUShort() || file.uncompressedSize == ZIP64_BYTES_THR) {
                file.uncompressedSize = when (val tryResult = reader.readU64Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                consumedLen += sizeOf<ULong>(typeLayoutT = PrimitiveLayouts.U64)
            }
            if (len >= 24u.toUShort() || file.compressedSize == ZIP64_BYTES_THR) {
                file.compressedSize = when (val tryResult = reader.readU64Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                consumedLen += sizeOf<ULong>(typeLayoutT = PrimitiveLayouts.U64)
            }
            if (len >= 24u.toUShort() || file.headerStart == ZIP64_BYTES_THR) {
                file.headerStart = when (val tryResult = reader.readU64Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                consumedLen += sizeOf<ULong>(typeLayoutT = PrimitiveLayouts.U64)
            }
            val leftoverLen = (len.toInt()).checkedSub(consumedLen) ?: return Result.Err(InvalidArchive("ZIP64 extra-data field is the wrong length"))
            when (val tryResult = reader.readExact(Vec.fromElem(0u.toUByte(), leftoverLen))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            return Result.Ok(true)
        }
        0x000au.toUShort() -> {
            // NTFS extra field
            file.extraFields.push(ExtraField.Ntfs(when (val tryResult = Ntfs.tryFromReader(reader, len)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }))
        }
        0x9901u.toUShort() -> {
            // AES
            if (len != 7u.toUShort()) {
                return Result.Err(ZipError.UnsupportedArchive("AES extra data field has an unsupported length"))
            }
            val vendorVersion = when (val tryResult = reader.readU16Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            val vendorId = when (val tryResult = reader.readU16Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            val out = ubyteArrayOf(0u.toUByte())
            when (val tryResult = reader.readExact(out.toMutableList())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            val aesMode = out[0]
            val compressionMethod = CompressionMethod.parseFromU16(when (val tryResult = reader.readU16Le()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) })
            if (vendorId != 0x4541u.toUShort()) {
                return Result.Err(InvalidArchive("Invalid AES vendor"))
            }
            val vendorVersion1 =
                when (vendorVersion) {
                    0x0001u.toUShort() -> AesVendorVersion.Ae1
                    0x0002u.toUShort() -> AesVendorVersion.Ae2
                    else -> { return Result.Err(InvalidArchive("Invalid AES vendor version")) }
                }
            when (aesMode) {
                0x01u.toUByte() -> file.aesMode = Triple(AesMode.Aes128, vendorVersion1, compressionMethod)
                0x02u.toUByte() -> file.aesMode = Triple(AesMode.Aes192, vendorVersion1, compressionMethod)
                0x03u.toUByte() -> file.aesMode = Triple(AesMode.Aes256, vendorVersion1, compressionMethod)
                else -> { return Result.Err(InvalidArchive("Invalid AES encryption strength")) }
            }
            file.compressionMethod = compressionMethod
            file.aesExtraDataStart = bytesAlreadyRead
        }
        0x5455u.toUShort() -> {
            // extended timestamp
            // https://libzip.org/specifications/extrafld.txt
            file.extraFields.push(ExtraField.ExtendedTimestamp(when (val tryResult = ExtendedTimestamp.tryFromReader(reader, len)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }))
        }
        0x6375u.toUShort() -> {
            // Info-ZIP Unicode Comment Extra Field
            // APPNOTE 4.6.8 and https://libzip.org/specifications/extrafld.txt
            file.fileComment = when (val tryResult = fromUtf8String(when (val tryResult = when (val tryResult = UnicodeExtraField.tryFromReader(reader, len)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }.unwrapValid(file.fileComment.encodeToByteArray().map { it.toUByte() })) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }.intoVec())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }.into()
        }
        0x7075u.toUShort() -> {
            // Info-ZIP Unicode Path Extra Field
            // APPNOTE 4.6.9 and https://libzip.org/specifications/extrafld.txt
            file.fileNameRaw = when (val tryResult = when (val tryResult = UnicodeExtraField.tryFromReader(reader, len)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }.unwrapValid(file.fileNameRaw)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            file.fileName = when (val tryResult = fromUtf8String(file.fileNameRaw.clone().intoVec())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }.intoBoxedStr()
            file.isUtf8 = true
        }
        else -> {
            when (val tryResult = reader.readExact(Vec.fromElem(0u.toUByte(), len.toInt()))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            // Other fields are ignored
        }
    }
    return Result.Ok(false)
}

/**
 * A trait for exposing file metadata inside the zip.
 */
public interface HasZipMetadata {
    /**
     * Get the file metadata
     */
    public fun getMetadata(): ZipFileData
}

public fun <R : Read<R>> ZipFileSeek<R>.read(buf: MutableList<UByte>): Result<Int, Error> =
    when (val matchVal = this.reader) {
        is ZipFileSeekReader.Raw -> {
            val (r) = matchVal
            r.read(buf)
        }
    }

public fun <R : Seek> ZipFileSeek<R>.seek(pos: SeekFrom): Result<ULong, Error> =
    when (val matchVal = this.reader) {
        is ZipFileSeekReader.Raw -> {
            val (r) = matchVal
            r.seek(pos)
        }
    }

/**
 * Read ZipFile structures from a non-seekable reader.
 *
 * This is an alternative method to read a zip file. If possible, use the ZipArchive functions
 * as some information will be missing when reading this manner.
 *
 * Reads a file header from the start of the stream. Will return `Ok(Some(..))` if a file is
 * present at the start of the stream. Returns `Ok(None)` if the start of the central directory
 * is encountered. No more files should be read after this.
 *
 * The Drop implementation of ZipFile ensures that the reader will be correctly positioned after
 * the structure is done.
 *
 * Missing fields are:
 * * `comment`: set to an empty string
 * * `dataStart`: set to 0
 * * `externalAttributes`: `unixMode()`: will return None
 */
public fun <R : Read<R>> readZipfileFromStream(reader: R): ZipResult<ZipFile?> {
    // We can't use the typical ::parse() method, as we follow separate code paths depending on the
    // "magic" value (since the magic value will be from the central directory header if we've
    // finished iterating over all the actual files).
    // Note: smallvec?
    val block = ZipLocalEntryBlock.zeroed()
    when (val tryResult = reader.readExact(block.asBytesMut())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    when (block.magic().fromLe()) {
        Magic.LOCAL_FILE_HEADER_SIGNATURE -> Unit
        Magic.CENTRAL_DIRECTORY_HEADER_SIGNATURE -> { return Result.Ok(null) }
        else -> { return Result.Err(ZipLocalEntryBlock.WRONG_MAGIC_ERROR) }
    }
    val block1 = block.fromLe()
    val result = when (val tryResult = ZipFileData.fromLocalBlock(block1, reader)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
    run {
        val matchVal = parseExtraField(result)
        when {
            matchVal is Result.Ok -> {}
            matchVal is Result.Err && matchVal.errValue() is ZipError.Io -> {}
            matchVal is Result.Err -> {
                val e = matchVal.errValue()
                return Result.Err(e)
            }
            else -> error("unreachable")
        }
    }
    val limitReader = (((reader as Any?) as Read<*>)).take(result.compressedSize)
    val resultCrc32 = result.crc32
    val resultCompressionMethod = result.compressionMethod
    val cryptoReader = when (val tryResult = makeCryptoReader(result, limitReader, null, null)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
    return Result.Ok(ZipFile(data = result, reader = when (val tryResult = makeReader(resultCompressionMethod, resultCrc32, cryptoReader)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }))
}

/**
 * A filter that determines whether an entry should be ignored when searching
 * for the root directory of a Zip archive.
 *
 * Returns `true` if the entry should be considered, and `false` if it should
 * be ignored.
 *
 * See [rootDirCommonFilter] for a sensible default filter.
 */
public interface RootDirFilter : (Path) -> Boolean

/**
 * Common filters when finding the root directory of a Zip archive.
 *
 * This filter is a sensible default for most use cases and filters out common
 * system files that are usually irrelevant to the contents of the archive.
 *
 * Currently, the filter ignores:
 * - `/ __MACOSX /`
 * - `/.DsStore`
 * - `/ Thumbs.db`
 *
 * **This function is not guaranteed to be stable and may change in future versions.**
 *
 * # Example
 *
 * ```kotlin
 * import zip.read.rootDirCommonFilter
 *
 * check(rootDirCommonFilter(Path.new("foo.txt")))
 * check(!rootDirCommonFilter(Path.new(".DsStore")))
 * check(!rootDirCommonFilter(Path.new("Thumbs.db")))
 * check(!rootDirCommonFilter(Path.new("__MACOSX")))
 * check(!rootDirCommonFilter(Path.new("__MACOSX/foo.txt")))
 * ```
 */
public fun rootDirCommonFilter(path: Path): Boolean {
    val COMMON_FILTER_ROOT_FILES: List<String> = listOf(".DS_Store", "Thumbs.db")
    if (path.startsWith("__MACOSX")) {
        return false
    }
    if (path.components().count() == 1 &&
        path.fileName().isSomeAnd({ fileName ->
            COMMON_FILTER_ROOT_FILES.map({ OsStr.new(it) }).any({ cmp -> cmp == fileName })
        })) {
        return false
    }
    return true
}
