// port-lint: tests spec.rs
package io.github.kotlinmania.zip.spec

import io.github.kotlinmania.zip.result.ZipError

public open class TestBlock(
    public var magic: Magic,
    public var fileNameLength: UShort,
) : Pod<TestBlock>, FixedSizeBlock<TestBlock> {
    public open fun clone(): TestBlock = TestBlock(magic, fileNameLength)

    public override fun magic(): Magic = this.magic

    init {
        toAndFromLe(Pair(magic, Magic), Pair(fileNameLength, u16))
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
        val c = Cursor.new(mutableListOf())
        block.write(c).unwrap()
        c.setPosition(0)
        val block2 = TestBlock.parse(c).unwrap()
        check(block == block2)
    }
}
