// port-lint: source read/config.rs
package io.github.kotlinmania.zip.read.config

/**
 * Configuration for reading ZIP archives.
 */
public open class Config(
    /**
     * An offset into the reader to use to find the start of the archive.
     */
    public var archiveOffset: ArchiveOffset,
) {
    public open fun clone(): Config = Config(archiveOffset)

    override fun toString(): String = "Config(archiveOffset=$archiveOffset)"

    public companion object {
        public fun default(): Config = Config(null as ArchiveOffset)
    }
}

/**
 * The offset of the start of the archive from the beginning of the reader.
 */
public sealed class ArchiveOffset {
    /**
     * Try to detect the archive offset automatically.
     *
     * This will look at the central directory specified by `FromCentralDirectory` for a header.
     * If missing, this will behave as if `None` were specified.
     */
    public data object Detect : ArchiveOffset()
    /**
     * Use the central directory length and offset to determine the start of the archive.
     */
    public data object FromCentralDirectory : ArchiveOffset()
    /**
     * Specify a fixed archive offset.
     */
    public data class Known(public var value: ULong) : ArchiveOffset()

    public fun rustEquals(other: ArchiveOffset): Boolean = this == other
}
