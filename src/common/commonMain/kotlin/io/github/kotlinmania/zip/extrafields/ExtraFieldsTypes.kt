package io.github.kotlinmania.zip.extrafields

import io.github.kotlinmania.zip.extrafields.ntfs.Ntfs

/**
 * marker trait to denote the place where this extra field has been stored
 */
public interface ExtraFieldVersion

/**
 * contains one extra field
 */
public sealed class ExtraField {
    /**
     * NTFS extra field
     */
    public data class Ntfs(public var value: io.github.kotlinmania.zip.extrafields.ntfs.Ntfs) : ExtraField()
    /**
     * extended timestamp, as described in <https://libzip.org/specifications/extrafld.txt>
     */
    public data class ExtendedTimestamp(public var value: io.github.kotlinmania.zip.extrafields.ExtendedTimestamp) : ExtraField()
}
