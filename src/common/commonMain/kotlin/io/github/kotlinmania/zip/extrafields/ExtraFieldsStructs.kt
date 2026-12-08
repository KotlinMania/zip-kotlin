package io.github.kotlinmania.zip.extrafields

/**
 * use this to mark extra fields specified in a local header
 */
public open class LocalHeaderVersion : ExtraFieldVersion {
    public open fun clone(): LocalHeaderVersion = LocalHeaderVersion()

    public companion object
}

/**
 * use this to mark extra fields specified in the central header
 */
public open class CentralHeaderVersion : ExtraFieldVersion {
    public open fun clone(): CentralHeaderVersion = CentralHeaderVersion()

    public companion object
}
