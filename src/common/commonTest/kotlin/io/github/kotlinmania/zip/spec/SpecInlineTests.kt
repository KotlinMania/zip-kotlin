// port-lint: tests spec.rs
package io.github.kotlinmania.zip.spec

import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.new
import io.github.kotlinmania.rustlang.core.io.cursor.Cursor
import io.github.kotlinmania.rustlang.core.num.fromLeUShort
import io.github.kotlinmania.rustlang.core.num.toLe
import io.github.kotlinmania.zip.result.ZipError

// Convert all the fields of a struct *from* little-endian representations.
//
// Convert all the fields of a struct *into* little-endian representations.
//
// Implement `fromLe()` and `toLe()`, providing the field specification to both macros
// and methods.

public open class TestBlock(
    internal var magic: Magic,
    public var fileNameLength: UShort,
) : Pod<TestBlock>, FixedSizeBlock<TestBlock> {
    public open fun clone(): TestBlock = TestBlock(magic, fileNameLength)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TestBlock) return false
        if (this.magic != other.magic) return false
        if (this.fileNameLength != other.fileNameLength) return false
        return true
    }

    override fun hashCode(): Int {
        var result = this.magic.hashCode()
        result = 31 * result + this.fileNameLength.hashCode()
        return result
    }

    override fun toString(): String = "TestBlock(magic=$magic, fileNameLength=$fileNameLength)"

    public override val MAGIC: Magic
        get() = Companion.MAGIC

    public override fun magic(): Magic = this.magic

    public override val WRONG_MAGIC_ERROR: ZipError
        get() = Companion.WRONG_MAGIC_ERROR

    public override fun fromLe(): TestBlock {
        this.magic = Magic.fromLe(this.magic)
        this.fileNameLength = fromLeUShort(this.fileNameLength)
        return this
    }

    public override fun toLe(): TestBlock {
        this.magic = Magic.toLe(this.magic)
        this.fileNameLength = this.fileNameLength.toLe()
        return this
    }

    public companion object {
        public val MAGIC: Magic = Magic.literal(0x01111u)

        public val WRONG_MAGIC_ERROR: ZipError = ZipError.InvalidArchive("unreachable")
    }
}

public class SpecInlineTests {
    /**
     * Demonstrate that a block object can be safely written to memory and deserialized back out.
     */
    @kotlin.test.Test
    public fun blockSerde() {
        val block = TestBlock(magic = TestBlock.MAGIC, fileNameLength = 3u.toUShort())
        val c = Cursor.new(Vec.new())
        block.write(c).unwrap()
        c.setPosition(0)
        val block2 = TestBlock.parse(c).unwrap()
        check(block == block2)
    }
}
