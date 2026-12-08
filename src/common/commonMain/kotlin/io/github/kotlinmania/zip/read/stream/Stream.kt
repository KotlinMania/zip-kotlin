// port-lint: source read/stream.rs
package io.github.kotlinmania.zip.read.stream

import io.github.kotlinmania.indexmap.IndexMap
import io.github.kotlinmania.rustlang.alloc.io.copy.copy
import io.github.kotlinmania.rustlang.alloc.io.read.Read
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.withCapacity
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.str.rustChars
import io.github.kotlinmania.rustlang.std.fs.File
import io.github.kotlinmania.rustlang.std.fs.createDirAll
import io.github.kotlinmania.rustlang.std.fs.setPermissions
import io.github.kotlinmania.rustlang.std.os.unix.fs.PermissionsExt
import io.github.kotlinmania.rustlang.std.os.unix.fs.permissionsExtFromModePermissions
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.zip.read.ZipFile
import io.github.kotlinmania.zip.read.centralHeaderToZipFileInner
import io.github.kotlinmania.zip.read.makeSymlink
import io.github.kotlinmania.zip.read.readZipfileFromStream
import io.github.kotlinmania.zip.result.ZipError
import io.github.kotlinmania.zip.result.ZipResult
import io.github.kotlinmania.zip.types.ZipCentralEntryBlock
import io.github.kotlinmania.zip.types.ZipFileData

public fun interface FnCallback {
    public operator fun invoke(arg0: Path): Boolean
}

/**
 * Stream decoder for zip.
 */
public open class ZipStreamReader<R>(
    public var value: R,
) {
    public var field0: R
        get() = value
        set(v) {
            value = v
        }

    override fun toString(): String = "ZipStreamReader(value=$value)"

    public companion object {
        /**
         * Create a new ZipStreamReader
         */
        public fun <R> new(reader: R): ZipStreamReader<R> = ZipStreamReader(reader)
    }
}

public fun <R : Read<R>> ZipStreamReader<R>.parseCentralDirectory(): ZipResult<ZipStreamFileMetadata> {
    // Give archiveOffset and centralHeaderStart dummy value 0, since
    // they are not used in the output.
    val archiveOffset = 0uL
    val centralHeaderStart = 0uL
    // Parse central header
    val block = when (val tryResult = ZipCentralEntryBlock.parse(this.value)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
    val file = when (val tryResult = centralHeaderToZipFileInner(this.value, archiveOffset, centralHeaderStart, block)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
    return Result.Ok(ZipStreamFileMetadata(file))
}

/**
 * Iterate over the stream and extract all file and their
 * metadata.
 */
public fun <R : Read<R>, V : ZipStreamVisitor> ZipStreamReader<R>.visit(visitor: V): ZipResult<Unit> {
    while (true) {
        val matchVal = when (val tryResult = readZipfileFromStream(this.value)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
        if (matchVal == null) break
        val file = matchVal
        when (val tryResult = visitor.visitFile(file)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
    }
    while (true) {
        val matchVal1 = this.parseCentralDirectory()
        if (matchVal1 !is Result.Ok) break
        val metadata = matchVal1.okValue()
        when (val tryResult = visitor.visitAdditionalMetadata(metadata)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
    }
    return Result.Ok(Unit)
}

/**
 * Extract a Zip archive into a directory, overwriting files if they
 * already exist. Paths are sanitized with [ZipFile.enclosedName].
 *
 * Extraction is not atomic; If an error is encountered, some of the files
 * may be left on disk.
 */
public fun <R : Read<R>> ZipStreamReader<R>.extract(directory: Path): ZipResult<Unit> {
    open class Extractor(
        public var field0: PathBuf,
        public var field1: IndexMap<String, Unit>,
    ) : ZipStreamVisitor {
        public override fun visitFile(file: ZipFile): ZipResult<Unit> {
            this.field1.insert(file.name(), Unit)
            val outpath = this.field0.clone()
            when (val tryResult = file.safePreparePath(this.field0, outpath, null)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
            if (file.isSymlink()) {
                val target = Vec.withCapacity<UByte>(file.size().toInt())
                when (val tryResult = file.readToEnd(target)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                when (val tryResult = makeSymlink(outpath, target, this.field1)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err(tryResult.errValue()); else -> error("Unexpected Result variant: $tryResult") }
                return Result.Ok(Unit)
            }
            if (file.isDir()) {
                when (val tryResult = createDirAll(outpath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            } else {
                val outfile = when (val tryResult = File.create(outpath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                when (val tryResult = copy(file, outfile)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            }
            return Result.Ok(Unit)
        }

        public override fun visitAdditionalMetadata(metadata: ZipStreamFileMetadata): ZipResult<Unit> {
            run {
                val filepath = when (val tryResult = run { val optRecv0 = metadata.enclosedName(); val optErr0 = ZipError.InvalidArchive("Invalid file path"); if (optRecv0 != null) Result.Ok<PathBuf, ZipError>(optRecv0) else Result.Err<PathBuf, ZipError>(optErr0) }) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                val outpath = this.field0.join(filepath)
                when (val matchVal = metadata.unixMode()) {
                    null -> {}
                    else -> {
                        val mode = matchVal
                        when (val tryResult = setPermissions(outpath, permissionsExtFromModePermissions(mode))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                    }
                }
            }
            return Result.Ok(Unit)
        }
    }
    when (val tryResult = createDirAll(directory)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    val directory1 = when (val tryResult = directory.canonicalize()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
    return this.visit(Extractor(directory1, IndexMap.new()))
}

/**
 * Visitor for ZipStreamReader
 */
public interface ZipStreamVisitor {
    /**
     *  * `file` - contains the content of the file and most of the metadata,
     *    except:
     *     - `comment`: set to an empty string
     *     - `dataStart`: set to 0
     *     - `externalAttributes`: `unixMode()`: will return None
     */
    public fun visitFile(file: ZipFile): ZipResult<Unit>

    /**
     * This function is guranteed to be called after all `visitFile`s.
     *
     *  * `metadata` - Provides missing metadata in `visitFile`.
     */
    public fun visitAdditionalMetadata(metadata: ZipStreamFileMetadata): ZipResult<Unit>
}

/**
 * Additional metadata for the file.
 */
public open class ZipStreamFileMetadata(
    public var value: ZipFileData,
) {
    public var field0: ZipFileData
        get() = value
        set(v) {
            value = v
        }

    override fun toString(): String = "ZipStreamFileMetadata(value=$value)"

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
    public open fun name(): String = this.value.fileName

    /**
     * Get the name of the file, in the raw (internal) byte representation.
     *
     * The encoding of this data is currently undefined.
     */
    public open fun nameRaw(): List<UByte> = this.value.fileNameRaw

    /**
     * Rewrite the path, ignoring any path components with special meaning.
     *
     * - Absolute paths are made relative
     * - [std.path.Component.ParentDir]s are ignored
     * - Truncates the filename at a NULL byte
     *
     * This is appropriate if you need to be able to extract *something* from
     * any archive, but will easily misrepresent trivial paths like
     * `foo / .. / bar` as `foo / bar` (instead of `bar`). Because of this,
     * [ZipFile.enclosedName] is the better option in most scenarios.
     */
    public open fun mangledName(): PathBuf = this.value.fileNameSanitized()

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
    public open fun enclosedName(): PathBuf? = this.value.enclosedName()

    /**
     * Returns whether the file is actually a directory
     */
    public open fun isDir(): Boolean = (this.name().rustChars().lastOrNull()?.let({ c -> c == '/' || c == '\\' }) == true)

    /**
     * Returns whether the file is a regular file
     */
    public open fun isFile(): Boolean = !this.isDir()

    /**
     * Get the comment of the file
     */
    public open fun comment(): String = this.value.fileComment

    /**
     * Get unix mode for the file
     */
    public open fun unixMode(): UInt? = this.value.unixMode()

    public companion object
}
