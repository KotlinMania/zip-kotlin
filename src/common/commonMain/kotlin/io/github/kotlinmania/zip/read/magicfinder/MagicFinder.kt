// port-lint: source read/magic_finder.rs
package io.github.kotlinmania.zip.read.magicfinder

import io.github.kotlinmania.memchr.memmem.Finder
import io.github.kotlinmania.memchr.memmem.FinderRev
import io.github.kotlinmania.rustlang.alloc.io.read.Read
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.cmp.min
import io.github.kotlinmania.rustlang.core.io.seek.Seek
import io.github.kotlinmania.rustlang.core.io.seek.SeekFrom
import io.github.kotlinmania.rustlang.core.num.saturatingAdd
import io.github.kotlinmania.rustlang.core.num.saturatingSub
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.zip.read.seek
import io.github.kotlinmania.zip.result.ZipResult

public interface FinderDirection<T> {
    public fun new(needle: List<UByte>): T

    public fun resetCursor(bounds: Pair<ULong, ULong>, windowSize: Int): ULong

    public fun scopeWindow(window: List<UByte>, midWindowOffset: Int): Pair<List<UByte>, Int>

    public fun needle(): List<UByte>

    public fun find(haystack: List<UByte>): Int?

    public fun moveCursor(cursor: ULong, bounds: Pair<ULong, ULong>, windowSize: Int): ULong?

    public fun moveScope(offset: Int): Int
}

public open class Forward(
    public var value: Finder,
) : FinderDirection<Forward> {
    public var field0: Finder
        get() = value
        set(v) {
            value = v
        }

    public override fun new(needle: List<UByte>): Forward = Companion.new(needle)

    public override fun resetCursor(bounds: Pair<ULong, ULong>, windowSize: Int): ULong = Companion.resetCursor(bounds, windowSize)

    public override fun scopeWindow(window: List<UByte>, midWindowOffset: Int): Pair<List<UByte>, Int> = Companion.scopeWindow(window, midWindowOffset)

    public override fun find(haystack: List<UByte>): Int? = this.value.find(haystack)

    public override fun needle(): List<UByte> = this.value.needle()

    public override fun moveCursor(cursor: ULong, bounds: Pair<ULong, ULong>, windowSize: Int): ULong? {
        val magicOverlap = this.needle().size.saturatingSub(1).toULong()
        val next = cursor.saturatingAdd(windowSize.toULong() - magicOverlap)
        return if (next >= bounds.second) {
            null
        } else {
            next
        }
    }

    public override fun moveScope(offset: Int): Int = offset + this.needle().size

    public companion object {
        public fun new(needle: List<UByte>): Forward = Forward(Finder.new(needle))

        public fun resetCursor(tupleArg0: Pair<ULong, ULong>, arg1: Int): ULong {
            val (startInclusive, _) = tupleArg0
            return startInclusive
        }

        public fun scopeWindow(window: List<UByte>, midWindowOffset: Int): Pair<List<UByte>, Int> = Pair(((window).subList(midWindowOffset, (window).size)), midWindowOffset)
    }
}

public open class Backwards(
    public var value: FinderRev,
) : FinderDirection<Backwards> {
    public var field0: FinderRev
        get() = value
        set(v) {
            value = v
        }

    public override fun new(needle: List<UByte>): Backwards = Companion.new(needle)

    public override fun resetCursor(bounds: Pair<ULong, ULong>, windowSize: Int): ULong = Companion.resetCursor(bounds, windowSize)

    public override fun scopeWindow(window: List<UByte>, midWindowOffset: Int): Pair<List<UByte>, Int> = Companion.scopeWindow(window, midWindowOffset)

    public override fun find(haystack: List<UByte>): Int? = this.value.rfind(haystack)

    public override fun needle(): List<UByte> = this.value.needle()

    public override fun moveCursor(cursor: ULong, bounds: Pair<ULong, ULong>, windowSize: Int): ULong? {
        val magicOverlap = this.needle().size.saturatingSub(1).toULong()
        return if (cursor <= bounds.first) {
            null
        } else {
            cursor.saturatingAdd(magicOverlap).saturatingSub(windowSize.toULong()).clamp(bounds.first, bounds.second)
        }
    }

    public override fun moveScope(offset: Int): Int = offset

    public companion object {
        public fun new(needle: List<UByte>): Backwards = Backwards(FinderRev.new(needle))

        public fun resetCursor(bounds: Pair<ULong, ULong>, windowSize: Int): ULong = bounds.second.saturatingSub(windowSize.toULong()).clamp(bounds.first, bounds.second)

        public fun scopeWindow(window: List<UByte>, midWindowOffset: Int): Pair<List<UByte>, Int> = Pair(((window).subList(0, midWindowOffset)), 0)
    }
}

/**
 * A utility for finding magic symbols from the end of a seekable reader.
 *
 * Can be repurposed to recycle the internal buffer.
 */
public open class MagicFinder<Direction>(
    public var buffer: List<UByte>,
    public var finder: Direction,
    public var cursor: ULong,
    public var midBufferOffset: Int?,
    public var bounds: Pair<ULong, ULong>,
) {
    public companion object
}

/**
 * Create a new magic bytes finder to look within specific bounds.
 */
public fun <T : FinderDirection<T>> MagicFinder.Companion.new(magicBytes: List<UByte>, startInclusive: ULong, endExclusive: ULong, newTFn: (List<UByte>) -> T, resetCursorTFn: (Pair<ULong, ULong>, Int) -> ULong): MagicFinder<T> {
    val BUFFER_SIZE: Int = 2048
    // Smaller buffer size would be unable to locate bytes.
    // Equal buffer size would stall (the window could not be moved).
    check(BUFFER_SIZE >= magicBytes.size)
    return MagicFinder(buffer = Vec.fromElem(0, BUFFER_SIZE).intoBoxedSlice(), finder = newTFn(magicBytes), cursor = resetCursorTFn(Pair(startInclusive, endExclusive), BUFFER_SIZE), midBufferOffset = null, bounds = Pair(startInclusive, endExclusive))
}

/**
 * Repurpose the finder for different bytes or bounds.
 */
public fun <T : FinderDirection<T>> MagicFinder<T>.repurpose(magicBytes: List<UByte>, bounds: Pair<ULong, ULong>, newTFn: (List<UByte>) -> T, resetCursorTFn: (Pair<ULong, ULong>, Int) -> ULong): MagicFinder<T> {
    check(this.buffer.size >= magicBytes.size)
    this.finder = newTFn(magicBytes)
    this.cursor = resetCursorTFn(bounds, this.buffer.size)
    this.bounds = bounds
    // Reset the mid-buffer offset, to invalidate buffer content.
    this.midBufferOffset = null
    return this
}

/**
 * Find the next magic bytes in the direction specified in the type.
 */
public fun <T : FinderDirection<T>, R> MagicFinder<T>.next(reader: R, scopeWindowTFn: (List<UByte>, Int) -> Pair<List<UByte>, Int>): ZipResult<ULong?> where R : Read<R>, R : Seek {
    while (true) {
        if (this.cursor < this.bounds.first || this.cursor >= this.bounds.second) {
            // The finder is consumed
            break
        }
        // Position the window and ensure correct length
        val windowStart = this.cursor
        val windowEnd = this.cursor.saturatingAdd(this.buffer.size.toULong()).min(this.bounds.second)
        if (windowEnd <= windowStart) {
            // Short-circuit on zero-sized windows to prevent loop
            break
        }
        val window = ((this.buffer).subList(0, (windowEnd - windowStart).toInt()))
        if (this.midBufferOffset == null) {
            when (val tryResult = reader.seek(SeekFrom.Start(windowStart))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            when (val tryResult = reader.readExact(window)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
        }
        val (window1, windowStartOffset) =
            when (val matchVal = this.midBufferOffset) {
                null -> Pair(window, 0)
                else -> {
                    val midBufferOffset = matchVal
                    scopeWindowTFn(window, midBufferOffset)
                }
            }
        when (val matchVal1 = this.finder.find(window1)) {
            null -> {}
            else -> {
                val offset = matchVal1
                val magicPos = windowStart + windowStartOffset.toULong() + offset.toULong()
                when (val tryResult = reader.seek(SeekFrom.Start(magicPos))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                this.midBufferOffset = this.finder.moveScope(windowStartOffset + offset)
                return Result.Ok(magicPos)
            }
        }
        this.midBufferOffset = null
        when (val matchVal2 = this.finder.moveCursor(this.cursor, this.bounds, this.buffer.size)) {
            null -> {
                // Destroy the finder when we've reached the end of the bounds.
                this.bounds = this.bounds.copy(first = this.bounds.second)
                break
            }
            else -> {
                val newCursor = matchVal2
                this.cursor = newCursor
            }
        }
    }
    return Result.Ok(null)
}

/**
 * A magic bytes finder with an optimistic guess that is tried before
 * the inner finder begins searching from end. This enables much faster
 * lookup in files without appended junk, because the magic bytes will be
 * found directly.
 *
 * The guess can be marked as mandatory to produce an error. This is useful
 * if the ArchiveOffset is known and auto-detection is not desired.
 */
public open class OptimisticMagicFinder<Direction>(
    public var inner: MagicFinder<Direction>,
    public var initialGuess: Pair<ULong, Boolean>?,
) {
    public companion object {
        /**
         * Create a new empty optimistic magic bytes finder.
         */
        public fun <Direction : FinderDirection<Direction>> newEmpty(): OptimisticMagicFinder<Direction> = OptimisticMagicFinder(inner = MagicFinder.new(listOf(), 0uL, 0uL), initialGuess = null)
    }
}

/**
 * This is a temporary restriction, to avoid heap allocation in [Self.nextBack].
 *
 * We only use magic bytes of size 4 at the moment.
 */
public val STACK_BUFFER_SIZE: Int = 8

/**
 * Repurpose the finder for different bytes, bounds and initial guesses.
 */
public fun <Direction : FinderDirection<Direction>> OptimisticMagicFinder<Direction>.repurpose(magicBytes: List<UByte>, bounds: Pair<ULong, ULong>, initialGuess: Pair<ULong, Boolean>?): OptimisticMagicFinder<Direction> {
    check(magicBytes.size <= STACK_BUFFER_SIZE)
    this.inner.repurpose(magicBytes, bounds)
    this.initialGuess = initialGuess
    return this
}

/**
 * Equivalent to `nextBack`, with an optional initial guess attempted before
 * proceeding with reading from the back of the reader.
 */
public fun <Direction : FinderDirection<Direction>, R> OptimisticMagicFinder<Direction>.next(reader: R): ZipResult<ULong?> where R : Read<R>, R : Seek {
    when (val matchVal = this.initialGuess) {
        null -> {}
        else -> {
            val v = matchVal.first
            val mandatory = matchVal.second
            when (val tryResult = reader.seek(SeekFrom.Start(v))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            val buffer = MutableList(STACK_BUFFER_SIZE) { 0 }
            val buffer1 = buffer.subList(0, this.inner.finder.needle().size)
            // Attempt to match only if there's enough space for the needle
            if (v.saturatingAdd(buffer1.len().toULong()) <= this.inner.bounds.second) {
                when (val tryResult = reader.readExact(buffer1)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                // If a match is found, yield it.
                if (this.inner.finder.needle() == buffer1) {
                    this.initialGuess.also { this.initialGuess = null }
                    when (val tryResult = reader.seek(SeekFrom.Start(v))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
                    return Result.Ok(v)
                }
            }
            // If a match is not found, but the initial guess was mandatory, return an error.
            if (mandatory) {
                return Result.Ok(null)
            }
            // If the initial guess was not mandatory, remove it, as it was not found.
            this.initialGuess.also { this.initialGuess = null }
        }
    }
    return this.inner.next(reader)
}
