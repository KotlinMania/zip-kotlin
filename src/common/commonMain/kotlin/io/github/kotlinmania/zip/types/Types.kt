// port-lint: source types.rs
package io.github.kotlinmania.zip.types

import io.github.kotlinmania.arbitrary.Arbitrary
import io.github.kotlinmania.arbitrary.Unstructured
import io.github.kotlinmania.chrono.naive.date.NaiveDate
import io.github.kotlinmania.chrono.naive.datetime.NaiveDateTime
import io.github.kotlinmania.chrono.naive.time.NaiveTime
import io.github.kotlinmania.chrono.traits.Datelike
import io.github.kotlinmania.chrono.traits.Timelike
import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.io.read.Read
import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.alloc.string.ToString
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.new
import io.github.kotlinmania.rustlang.alloc.vec.withCapacity
import io.github.kotlinmania.rustlang.core.char.methods.isAscii
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.cmp.Ordering
import io.github.kotlinmania.rustlang.core.cmp.Ordering.Equal
import io.github.kotlinmania.rustlang.core.cmp.Ordering.Greater
import io.github.kotlinmania.rustlang.core.cmp.Ordering.Less
import io.github.kotlinmania.rustlang.core.cmp.cmp
import io.github.kotlinmania.rustlang.core.cmp.max
import io.github.kotlinmania.rustlang.core.cmp.min
import io.github.kotlinmania.rustlang.core.convert.num.tryFrom
import io.github.kotlinmania.rustlang.core.fmt.Error
import io.github.kotlinmania.rustlang.core.mem.PrimitiveLayouts
import io.github.kotlinmania.rustlang.core.mem.TransparentTypeLayout
import io.github.kotlinmania.rustlang.core.mem.TypeLayout
import io.github.kotlinmania.rustlang.core.mem.UnresolvedTypeLayout
import io.github.kotlinmania.rustlang.core.mem.kmCompareValues
import io.github.kotlinmania.rustlang.core.mem.sizeOf
import io.github.kotlinmania.rustlang.core.num.checkedAdd
import io.github.kotlinmania.rustlang.core.num.checkedSub
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.fromUtf8
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.rustlang.std.ffi.OsStr
import io.github.kotlinmania.rustlang.std.path.Component
import io.github.kotlinmania.rustlang.std.path.MAIN_SEPARATOR
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.rustlang.std.sync.oncelock.OnceLock
import io.github.kotlinmania.time.Date
import io.github.kotlinmania.time.Month
import io.github.kotlinmania.time.OffsetDateTime
import io.github.kotlinmania.time.PrimitiveDateTime
import io.github.kotlinmania.time.Time
import io.github.kotlinmania.time.error.ComponentRange
import io.github.kotlinmania.zip.PathBuf
import io.github.kotlinmania.zip.compression.CompressionMethod
import io.github.kotlinmania.zip.extrafields.ExtraField
import io.github.kotlinmania.zip.result.DateTimeRangeError
import io.github.kotlinmania.zip.result.ZipError
import io.github.kotlinmania.zip.result.ZipResult
import io.github.kotlinmania.zip.spec.ExtraFieldMagic
import io.github.kotlinmania.zip.spec.FixedSizeBlock
import io.github.kotlinmania.zip.spec.Magic
import io.github.kotlinmania.zip.spec.Pod
import io.github.kotlinmania.zip.spec.ZIP64_BYTES_THR
import io.github.kotlinmania.zip.spec.isDir
import io.github.kotlinmania.zip.spec.toAndFromLe
import io.github.kotlinmania.zip.write.FileOptionExtension
import io.github.kotlinmania.zip.write.FileOptions

// Types that specify what is contained in a ZIP.

public val S_IFDIR: UInt = 16384u

public val S_IFREG: UInt = 32768u

public val S_IFLNK: UInt = 40960u

public open class ZipRawValues(
    public var crc32: UInt,
    public var compressedSize: ULong,
    public var uncompressedSize: ULong,
) {
    public companion object {
        public fun typeLayout(): TypeLayout<ZipRawValues> =
            object : TypeLayout<ZipRawValues> {
                override val alignBytes: Long = 8L
                override val sizeBytes: Long = 24L
                override fun readNative(addr: Long): ZipRawValues =
                    ZipRawValues(
                        (PrimitiveLayouts.U32).readNative(addr),
                        (PrimitiveLayouts.U64).readNative(addr + 8L),
                        (PrimitiveLayouts.U64).readNative(addr + 16L),
                    )
                override fun writeNative(addr: Long, value: ZipRawValues) {
                    (PrimitiveLayouts.U32).writeNative(addr, value.crc32)
                    (PrimitiveLayouts.U64).writeNative(addr + 8L, value.compressedSize)
                    (PrimitiveLayouts.U64).writeNative(addr + 16L, value.uncompressedSize)
                }
                override fun readBytes(buf: ByteArray, offset: Int): ZipRawValues =
                    ZipRawValues(
                        (PrimitiveLayouts.U32).readBytes(buf, offset),
                        (PrimitiveLayouts.U64).readBytes(buf, offset + 8),
                        (PrimitiveLayouts.U64).readBytes(buf, offset + 16),
                    )
                override fun writeBytes(buf: ByteArray, offset: Int, value: ZipRawValues) {
                    (PrimitiveLayouts.U32).writeBytes(buf, offset, value.crc32)
                    (PrimitiveLayouts.U64).writeBytes(buf, offset + 8, value.compressedSize)
                    (PrimitiveLayouts.U64).writeBytes(buf, offset + 16, value.uncompressedSize)
                }
            }
    }
}

public sealed class System(
    public val value: UByte,
) {
    public data object Dos : System(0u.toUByte())
    public data object Unix : System(3u.toUByte())
    public data object Unknown : System((Unix.value + 1u).toUByte())

    public fun rustEquals(other: System): Boolean = this == other

    public fun toByte(): Byte = value.toByte()

    public fun toUByte(): UByte = value

    public fun toShort(): Short = value.toShort()

    public fun toUShort(): UShort = value.toUShort()

    public fun toInt(): Int = value.toInt()

    public fun toUInt(): UInt = value.toUInt()

    public fun toLong(): Long = value.toLong()

    public fun toULong(): ULong = value.toULong()

    public companion object {
        public fun typeLayout(): TypeLayout<System> =
            TransparentTypeLayout<System, UByte>(PrimitiveLayouts.U8, { discriminant ->
                when (discriminant) {
                    System.Dos.value -> System.Dos
                    System.Unix.value -> System.Unix
                    System.Unknown.value -> System.Unknown
                    else -> throw IllegalArgumentException("Invalid System discriminant: " + discriminant)
                }
            }, { it.value })

        public fun from(system: UByte): System =
            when (system) {
                0u.toUByte() -> System.Dos
                3u.toUByte() -> System.Unix
                else -> System.Unknown
            }
    }
}

public fun UByte.Companion.from(system: System): UByte =
    when (system) {
        System.Dos -> 0u.toUByte()
        System.Unix -> 3u.toUByte()
        System.Unknown -> 4u.toUByte()
    }

/**
 * Representation of a moment in time.
 *
 * Zip files use an old format from DOS to store timestamps,
 * with its own set of peculiarities.
 * For example, it has a resolution of 2 seconds!
 *
 * A [DateTime] can be stored directly in a zipfile with [FileOptions.lastModifiedTime],
 * or read from one with [`ZipFile.lastModified`](read.ZipFile.lastModified).
 *
 * # Warning
 *
 * Because there is no timezone associated with the [DateTime], they should ideally only
 * be used for user-facing descriptions.
 *
 * Modern zip files store more precise timestamps; see [extraFields.ExtendedTimestamp]
 * for details.
 */
public open class DateTime(
    internal var datepart: UShort,
    internal var timepart: UShort,
) : Arbitrary {
    public open fun clone(): DateTime = DateTime(datepart, timepart)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DateTime) return false
        if (this.datepart != other.datepart) return false
        if (this.timepart != other.timepart) return false
        return true
    }

    override fun hashCode(): Int {
        var result = this.datepart.hashCode()
        result = 31 * result + this.timepart.hashCode()
        return result
    }

    public open fun fmt(f: StringBuilder): Result<Unit, Error> {
        if (this == DateTime.default()) {
            return run { f.append("DateTime::default()"); Result.Ok<Unit, Error>(Unit) }
        }
        return run { f.append("DateTime::from_date_and_time(${this.year()}, ${this.month()}, ${this.day()}, ${this.hour()}, ${this.minute()}, ${this.second()})?"); Result.Ok<Unit, Error>(Unit) }
    }

    public open fun cmp(other: DateTime): Ordering {
        if (kmCompareValues(this.year(), other.year()).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } } == Ordering.Less || kmCompareValues(this.year(), other.year()).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } } == Ordering.Greater) {
            val ord = kmCompareValues(this.year(), other.year()).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } }
            return ord
        }
        if (kmCompareValues(this.month(), other.month()).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } } == Ordering.Less || kmCompareValues(this.month(), other.month()).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } } == Ordering.Greater) {
            val ord1 = kmCompareValues(this.month(), other.month()).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } }
            return ord1
        }
        if (kmCompareValues(this.day(), other.day()).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } } == Ordering.Less || kmCompareValues(this.day(), other.day()).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } } == Ordering.Greater) {
            val ord2 = kmCompareValues(this.day(), other.day()).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } }
            return ord2
        }
        if (kmCompareValues(this.hour(), other.hour()).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } } == Ordering.Less || kmCompareValues(this.hour(), other.hour()).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } } == Ordering.Greater) {
            val ord3 = kmCompareValues(this.hour(), other.hour()).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } }
            return ord3
        }
        if (kmCompareValues(this.minute(), other.minute()).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } } == Ordering.Less || kmCompareValues(this.minute(), other.minute()).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } } == Ordering.Greater) {
            val ord4 = kmCompareValues(this.minute(), other.minute()).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } }
            return ord4
        }
        return kmCompareValues(this.second(), other.second()).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } }
    }

    public open fun partialCmp(other: DateTime): Ordering? = this.cmp(other)

    public open fun fmtDisplay(f: StringBuilder): Result<Unit, Error> = run { f.append("${this.year()}-${this.month()}-${this.day()} ${this.hour()}:${this.minute()}:${this.second()}"); Result.Ok<Unit, Error>(Unit) }

    /**
     * Indicates whether this date and time can be written to a zip archive.
     */
    public open fun isValid(): Boolean = DateTime.tryFromMsdos(this.datepart, this.timepart).isOk()

    /**
     * Gets the time portion of this datetime in the msdos representation
     */
    public open fun timepart(): UShort = this.timepart

    /**
     * Gets the date portion of this datetime in the msdos representation
     */
    public open fun datepart(): UShort = this.datepart

    /**
     * Converts the DateTime to a OffsetDateTime structure
     */
    public open fun toTime(): Result<OffsetDateTime, ComponentRange> = this.tryInto()

    /**
     * Get the year. There is no epoch, i.e. 2018 will be returned as 2018.
     */
    public open fun year(): UShort = (((this.datepart.toUInt() shr 9).toUShort()) + 1980u.toUShort()).toUShort()

    /**
     * Get the month, where 1 = january and 12 = december
     *
     * # Warning
     *
     * When read from a zip file, this may not be a reasonable value
     */
    public open fun month(): UByte = (((this.datepart and 0x1E0u.toUShort()).toUInt() shr 5).toUShort()).toUByte()

    /**
     * Get the day
     *
     * # Warning
     *
     * When read from a zip file, this may not be a reasonable value
     */
    public open fun day(): UByte = (this.datepart and 0x1Fu.toUShort()).toUByte()

    /**
     * Get the hour
     *
     * # Warning
     *
     * When read from a zip file, this may not be a reasonable value
     */
    public open fun hour(): UByte = ((this.timepart.toUInt() shr 11).toUShort()).toUByte()

    /**
     * Get the minute
     *
     * # Warning
     *
     * When read from a zip file, this may not be a reasonable value
     */
    public open fun minute(): UByte = (((this.timepart and 0x7E0u.toUShort()).toUInt() shr 5).toUShort()).toUByte()

    /**
     * Get the second
     *
     * # Warning
     *
     * When read from a zip file, this may not be a reasonable value
     */
    public open fun second(): UByte = (((this.timepart and 0x1Fu.toUShort()).toUInt() shl 1).toUShort()).toUByte()

    public open operator fun compareTo(other: DateTime): Int = when (this.cmp(other)) { Ordering.Less -> -1; Ordering.Greater -> 1; Ordering.Equal -> 0 }

    public companion object {
        public fun typeLayout(): TypeLayout<DateTime> =
            object : TypeLayout<DateTime> {
                override val alignBytes: Long = 2L
                override val sizeBytes: Long = 4L
                override fun readNative(addr: Long): DateTime =
                    DateTime(
                        (PrimitiveLayouts.U16).readNative(addr),
                        (PrimitiveLayouts.U16).readNative(addr + 2L),
                    )
                override fun writeNative(addr: Long, value: DateTime) {
                    (PrimitiveLayouts.U16).writeNative(addr, value.datepart)
                    (PrimitiveLayouts.U16).writeNative(addr + 2L, value.timepart)
                }
                override fun readBytes(buf: ByteArray, offset: Int): DateTime =
                    DateTime(
                        (PrimitiveLayouts.U16).readBytes(buf, offset),
                        (PrimitiveLayouts.U16).readBytes(buf, offset + 2),
                    )
                override fun writeBytes(buf: ByteArray, offset: Int, value: DateTime) {
                    (PrimitiveLayouts.U16).writeBytes(buf, offset, value.datepart)
                    (PrimitiveLayouts.U16).writeBytes(buf, offset + 2, value.timepart)
                }
            }

        /**
         * Returns the current time if possible, otherwise the default of 1980-01-01.
         */
        public fun defaultForWrite(): DateTime = DateTime.default()

        public fun arbitrary(u: Unstructured): io.github.kotlinmania.arbitrary.Result<DateTime> {
            val year: UShort = when (val tryResult = u.intInRange(1980..2107)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, Error>(tryResult.errValue()) }
            val month: UShort = when (val tryResult = u.intInRange(1..12)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, Error>(tryResult.errValue()) }
            val day: UShort = when (val tryResult = u.intInRange(1..31)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, Error>(tryResult.errValue()) }
            val datepart = day or ((month.toUInt() shl 5).toUShort()) or (((year - 1980u.toUShort()).toUInt() shl 9).toUShort())
            val hour: UShort = when (val tryResult = u.intInRange(0..23)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, Error>(tryResult.errValue()) }
            val minute: UShort = when (val tryResult = u.intInRange(0..59)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, Error>(tryResult.errValue()) }
            val second: UShort = when (val tryResult = u.intInRange(0..58)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, Error>(tryResult.errValue()) }
            val timepart = ((second.toUInt() shr 1).toUShort()) or ((minute.toUInt() shl 5).toUShort()) or ((hour.toUInt() shl 11).toUShort())
            return Result.Ok<DateTime, Error>(DateTime(datepart = datepart, timepart = timepart))
        }

        public fun tryFrom(value: NaiveDateTime): Result<DateTime, DateTimeRangeError> {
            return DateTime.fromDateAndTime(when (val tryResult = value.year().tryInto()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, DateTimeRangeError>(tryResult.errValue()) }, when (val tryResult = value.month().tryInto()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, DateTimeRangeError>(tryResult.errValue()) }, when (val tryResult = value.day().tryInto()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, DateTimeRangeError>(tryResult.errValue()) }, when (val tryResult = value.hour().tryInto()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, DateTimeRangeError>(tryResult.errValue()) }, when (val tryResult = value.minute().tryInto()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, DateTimeRangeError>(tryResult.errValue()) }, when (val tryResult = value.second().tryInto()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, DateTimeRangeError>(tryResult.errValue()) })
        }

        public fun tryFrom(values: Pair<UShort, UShort>): Result<DateTime, DateTimeRangeError> = DateTime.tryFromMsdos(values.first, values.second)

        /**
         * Constructs an `default` datetime of 1980-01-01 00:00:00
         */
        public fun default(): DateTime = DateTime(datepart = 0x21u.toUShort(), timepart = 0u.toUShort())

        /**
         * Converts an msdos (u16, u16) pair to a DateTime object
         *
         * # Safety
         * The caller must ensure the date and time are valid.
         */
        public fun fromMsdosUnchecked(datepart: UShort, timepart: UShort): DateTime = DateTime(datepart = datepart, timepart = timepart)

        /**
         * Converts an msdos (u16, u16) pair to a DateTime object if it represents a valid date and
         * time.
         */
        public fun tryFromMsdos(datepart: UShort, timepart: UShort): Result<DateTime, DateTimeRangeError> {
            val seconds = ((timepart and 0x1Fu.toUShort()).toUInt() shl 1).toUShort()
            val minutes = ((timepart and 0x7E0u.toUShort()).toUInt() shr 5).toUShort()
            val hours = ((timepart and 0xF800u.toUShort()).toUInt() shr 11).toUShort()
            val days = datepart and 0x1Fu.toUShort()
            val months = ((datepart and 0x1E0u.toUShort()).toUInt() shr 5).toUShort()
            val years = ((datepart and 0xFE00u.toUShort()).toUInt() shr 9).toUShort()
            return DateTime.fromDateAndTime(when (val tryResult = (years.checkedAdd(1980u.toUShort())?.let { Result.Ok<UShort, DateTimeRangeError>(it) } ?: Result.Err<UShort, DateTimeRangeError>(DateTimeRangeError()))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, DateTimeRangeError>(tryResult.errValue()) }, when (val tryResult = months.tryInto()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, DateTimeRangeError>(tryResult.errValue()) }, when (val tryResult = days.tryInto()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, DateTimeRangeError>(tryResult.errValue()) }, when (val tryResult = hours.tryInto()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, DateTimeRangeError>(tryResult.errValue()) }, when (val tryResult = minutes.tryInto()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, DateTimeRangeError>(tryResult.errValue()) }, when (val tryResult = seconds.tryInto()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, DateTimeRangeError>(tryResult.errValue()) })
        }

        /**
         * Constructs a DateTime from a specific date and time
         *
         * The bounds are:
         * * year: [1980, 2107]
         * * month: [1, 12]
         * * day: [1, 28..=31]
         * * hour: [0, 23]
         * * minute: [0, 59]
         * * second: [0, 58]
         */
        public fun fromDateAndTime(year: UShort, month: UByte, day: UByte, hour: UByte, minute: UByte, second: UByte): Result<DateTime, DateTimeRangeError> {
            fun isLeapYear(year1: UShort): Boolean = (year1 % 4u.toUShort() == 0u.toUShort()) && ((year1 % 25u.toUShort() != 0u.toUShort()) || (year1 % 16u.toUShort() == 0u.toUShort()))
            return if ((1980..2107).contains(year) && (1..12).contains(month) && (1..31).contains(day) && hour <= 23u.toUByte() && minute <= 59u.toUByte() && second <= 60u.toUByte()) {
                val second1 = second.min(58u.toUByte())
                // exFAT can't store leap seconds
                val maxDay =
                    when {
                        month == 1u.toUByte() || month == 3u.toUByte() || month == 5u.toUByte() || month == 7u.toUByte() || month == 8u.toUByte() || month == 10u.toUByte() || month == 12u.toUByte() -> 31
                        month == 4u.toUByte() || month == 6u.toUByte() || month == 9u.toUByte() || month == 11u.toUByte() -> 30
                        month == 2u.toUByte() && isLeapYear(year) -> 29
                        month == 2u.toUByte() -> 28
                        else -> error("unreachable")
                    }
                if (day > maxDay) {
                    return Result.Err<DateTime, DateTimeRangeError>(DateTimeRangeError())
                }
                val datepart = (day.toUShort()) or (((month.toUShort()).toUInt() shl 5).toUShort()) or (((year - 1980u.toUShort()).toUInt() shl 9).toUShort())
                val timepart = (((second1.toUShort()).toUInt() shr 1).toUShort()) or (((minute.toUShort()).toUInt() shl 5).toUShort()) or (((hour.toUShort()).toUInt() shl 11).toUShort())
                Result.Ok<DateTime, DateTimeRangeError>(DateTime(datepart = datepart, timepart = timepart))
            } else {
                Result.Err<DateTime, DateTimeRangeError>(DateTimeRangeError())
            }
        }

        /**
         * Converts a OffsetDateTime object to a DateTime
         *
         * Returns `Err` when this object is out of bounds
         */
        public fun fromTime(dt: OffsetDateTime): Result<DateTime, DateTimeRangeError> = dt.tryInto()

        public fun tryFrom(dt: OffsetDateTime): Result<DateTime, DateTimeRangeError> {
            return DateTime.fromDateAndTime(when (val tryResult = dt.year().tryInto()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<DateTime, DateTimeRangeError>(tryResult.errValue()) }, dt.month().into(), dt.day().toUByte(), dt.hour().toUByte(), dt.minute().toUByte(), dt.second().toUByte())
        }
    }
}

public fun tryFromNaiveDateTime(value: DateTime): Result<NaiveDateTime, DateTimeRangeError> {
    val date = when (val tryResult = NaiveDate.fromYmdOpt(value.year().toInt(), value.month().toUInt(), value.day().toUInt()).okOr(DateTimeRangeError())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<NaiveDateTime, DateTimeRangeError>(tryResult.errValue()) }
    val time = when (val tryResult = NaiveTime.fromHmsOpt(value.hour().toUInt(), value.minute().toUInt(), value.second().toUInt()).okOr(DateTimeRangeError())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<NaiveDateTime, DateTimeRangeError>(tryResult.errValue()) }
    return Result.Ok<NaiveDateTime, DateTimeRangeError>(NaiveDateTime.new(date, time))
}

public fun fromUShortUShort(dt: DateTime): Pair<UShort, UShort> = Pair(dt.datepart(), dt.timepart())

public fun tryFromOffsetDateTime(dt: DateTime): Result<OffsetDateTime, ComponentRange> {
    val date = when (val tryResult = Date.fromCalendarDate(dt.year().toInt(), when (val tryResult = Month.tryFrom(dt.month())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<OffsetDateTime, ComponentRange>(tryResult.errValue()) }, dt.day().toInt())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<OffsetDateTime, ComponentRange>(tryResult.errValue()) }
    val time = when (val tryResult = Time.fromHms(dt.hour().toInt(), dt.minute().toInt(), dt.second().toInt())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<OffsetDateTime, ComponentRange>(tryResult.errValue()) }
    return Result.Ok<OffsetDateTime, ComponentRange>(PrimitiveDateTime.new(date, time).assumeUtc())
}

public val MIN_VERSION: UByte = 10u.toUByte()

public val DEFAULT_VERSION: UByte = 45u.toUByte()

/**
 * Structure representing a ZIP file.
 */
public open class ZipFileData internal constructor(
    /**
     * Compatibility of the file attribute information
     */
    public var system: System,
    /**
     * Specification version
     */
    public var versionMadeBy: UByte,
    /**
     * True if the file is encrypted.
     */
    public var encrypted: Boolean,
    /**
     * True if fileName and fileComment are UTF8
     */
    internal var isUtf8: Boolean,
    /**
     * True if the file uses a data-descriptor section
     */
    public var usingDataDescriptor: Boolean,
    /**
     * Compression method used to store the file
     */
    public var compressionMethod: CompressionMethod,
    /**
     * Compression level to store the file
     */
    public var compressionLevel: Long?,
    /**
     * Last modified time. This will only have a 2 second precision.
     */
    public var lastModifiedTime: DateTime?,
    /**
     * CRC32 checksum
     */
    public var crc32: UInt,
    /**
     * Size of the file in the ZIP
     */
    public var compressedSize: ULong,
    /**
     * Size of the file when extracted
     */
    public var uncompressedSize: ULong,
    /**
     * Name of the file
     */
    public var fileName: String,
    /**
     * Raw file name. To be used when fileName was incorrectly decoded.
     */
    public var fileNameRaw: List<UByte>,
    extraFieldCtorArg: Vec<UByte, Global>?,
    centralExtraFieldCtorArg: Vec<UByte, Global>?,
    /**
     * File comment
     */
    public var fileComment: String,
    /**
     * Specifies where the local header of the file starts
     */
    public var headerStart: ULong,
    /**
     * Specifies where the extra data of the file starts
     */
    public var extraDataStart: ULong?,
    /**
     * Specifies where the central header of the file starts
     *
     * Note that when this is not known, it is set to 0
     */
    public var centralHeaderStart: ULong,
    /**
     * Specifies where the compressed data of the file starts
     */
    internal var dataStart: OnceLock<ULong>,
    /**
     * External file attributes
     */
    public var externalAttributes: UInt,
    /**
     * Reserve local ZIP64 extra field
     */
    public var largeFile: Boolean,
    /**
     * AES mode if applicable
     */
    public var aesMode: Triple<AesMode, AesVendorVersion, CompressionMethod>?,
    /**
     * Specifies where in the extra data the AES metadata starts
     */
    public var aesExtraDataStart: ULong,
    extraFieldsCtorArg: Vec<ExtraField, Global>,
) {
    /**
     * Extra field usually used for storage expansion
     */
    public var extraField: Vec<UByte, Global>? = extraFieldCtorArg
        internal set

    /**
     * Extra field only written to central directory
     */
    public var centralExtraField: Vec<UByte, Global>? = centralExtraFieldCtorArg
        internal set

    /**
     * extra fields, see <https://libzip.org/specifications/extrafld.txt>
     */
    public var extraFields: Vec<ExtraField, Global> = extraFieldsCtorArg
        internal set

    public open fun clone(): ZipFileData = ZipFileData(system, versionMadeBy, encrypted, isUtf8, usingDataDescriptor, compressionMethod, compressionLevel, lastModifiedTime, crc32, compressedSize, uncompressedSize, fileName, fileNameRaw, extraField, centralExtraField, fileComment, headerStart, extraDataStart, centralHeaderStart, dataStart, externalAttributes, largeFile, aesMode, aesExtraDataStart, extraFields)

    override fun toString(): String = "ZipFileData(system=$system, versionMadeBy=$versionMadeBy, encrypted=$encrypted, isUtf8=$isUtf8, usingDataDescriptor=$usingDataDescriptor, compressionMethod=$compressionMethod, compressionLevel=$compressionLevel, lastModifiedTime=$lastModifiedTime, crc32=$crc32, compressedSize=$compressedSize, uncompressedSize=$uncompressedSize, fileName=$fileName, fileNameRaw=$fileNameRaw, extraField=$extraField, centralExtraField=$centralExtraField, fileComment=$fileComment, headerStart=$headerStart, extraDataStart=$extraDataStart, centralHeaderStart=$centralHeaderStart, dataStart=$dataStart, externalAttributes=$externalAttributes, largeFile=$largeFile, aesMode=$aesMode, aesExtraDataStart=$aesExtraDataStart, extraFields=$extraFields)"

    /**
     * Get the starting offset of the data of the compressed file
     */
    public open fun dataStart(): ULong = this.dataStart.get()!!

    public open fun isDir(): Boolean = isDir(this.fileName)

    public open fun fileNameSanitized(): PathBuf {
        val noNullFilename =
            RustAllocString.from(when (val matchVal = this.fileName.indexOf('\u0000').takeIf { it >= 0 }) {
                null -> this.fileName
                else -> {
                    val index = matchVal
                    this.fileName.substring(0 until index)
                }
            })
        // zip files can contain both / and \ as separators regardless of the OS
        // and as we want to return a sanitized PathBuf that only supports the
        // OS separator let's convert incompatible separators to compatible ones
        val separator = MAIN_SEPARATOR
        val oppositeSeparator =
            when (separator) {
                '/' -> '\\'
                else -> '/'
            }
        val filename = noNullFilename.replace(oppositeSeparator.toString(), separator.toString())
        return Path.new(filename).components().filter({ component -> when (component) {
            is Component.Normal -> true
            else -> false
        } }).fold(PathBuf.new(), { path, cur ->
            path.push(cur.asOsStr())
            path
        })
    }

    /**
     * Simplify the file name by removing the prefix and parent directories and only return normal components
     */
    public open fun simplifiedComponents(): Vec<OsStr, Global>? {
        if (this.fileName.contains('\u0000')) {
            return null
        }
        val input = Path.new(OsStr.new(this.fileName))
        return io.github.kotlinmania.zip.path.simplifiedComponents(input)
    }

    public open fun enclosedName(): PathBuf? {
        if (this.fileName.contains('\u0000')) {
            return null
        }
        val path = PathBuf.from(RustAllocString.from(this.fileName).asStr())
        var depth = 0
        for (component in path.components()) {
            when (component) {
                is Component.Prefix -> { return null }
                Component.RootDir -> { return null }
                Component.ParentDir -> depth = (depth.checkedSub(1) ?: return null)
                is Component.Normal -> depth += 1
                Component.CurDir -> Unit
            }
        }
        return path
    }

    /**
     * Get unix mode for the file
     */
    public open fun unixMode(): UInt? {
        if (this.externalAttributes == 0u) {
            return null
        }
        return when (this.system) {
            System.Unix -> this.externalAttributes shr 16
            System.Dos -> {
                // Interpret MS-DOS directory bit
                var mode =
                    if (0x10u == (this.externalAttributes and 0x10u)) {
                        S_IFDIR or 509
                    } else {
                        S_IFREG or 436
                    }
                if (0x01u == (this.externalAttributes and 0x01u)) {
                    // Read-only bit; strip write permissions
                    mode = mode and 365
                }
                mode
            }
            else -> null
        }
    }

    /**
     * PKZIP version needed to open this file (from APPNOTE 4.4.3.2).
     */
    public open fun versionNeeded(): UShort {
        val compressionVersion: UShort =
            when (this.compressionMethod) {
                CompressionMethod.Stored -> MIN_VERSION.toUShort()
                CompressionMethod.Deflated -> 20u.toUShort()
                CompressionMethod.Bzip2 -> 46u.toUShort()
                CompressionMethod.Deflate64 -> 21u.toUShort()
                CompressionMethod.Xz -> 63u.toUShort()
                // APPNOTE doesn't specify a version for Zstandard
                else -> DEFAULT_VERSION.toUShort()
            }
        val cryptoVersion: UShort =
            if (this.aesMode != null) {
                51u.toUShort()
            } else if (this.encrypted) {
                20u.toUShort()
            } else {
                10u.toUShort()
            }
        val miscFeatureVersion: UShort =
            if (this.largeFile) {
                45u.toUShort()
            } else if ((this.unixMode()?.let({ mode -> mode and S_IFDIR == S_IFDIR }) == true)) {
                // file is directory
                20u.toUShort()
            } else {
                10u.toUShort()
            }
        return compressionVersion.max(cryptoVersion).max(miscFeatureVersion)
    }

    public open fun extraFieldLen(): Int = (this.extraField?.let({ v -> v.len() }) ?: 0)

    public open fun centralExtraFieldLen(): Int = (this.centralExtraField?.let({ v -> v.len() }) ?: 0)

    public open fun isUtf8(): Boolean = fromUtf8(this.fileNameRaw).isOk()

    public open fun isAscii(): Boolean = this.fileNameRaw.isAscii()

    public open fun flags(): UShort {
        val utf8Bit: UShort =
            if (this.isUtf8() && !this.isAscii()) {
                ((1u.toUShort()).toUInt() shl 11).toUShort()
            } else {
                0u.toUShort()
            }
        val encryptedBit: UShort =
            if (this.encrypted) {
                ((1u.toUShort()).toUInt() shl 0).toUShort()
            } else {
                0u.toUShort()
            }
        return utf8Bit or encryptedBit
    }

    public open fun clampSizeField(field: ULong): UInt =
        if (this.largeFile) {
            ZIP64_BYTES_THR.toUInt()
        } else {
            UInt.tryFrom(field.min(ZIP64_BYTES_THR.toULong())).unwrap()
        }

    public open fun localBlock(): ZipResult<ZipLocalEntryBlock> {
        val compressedSize: UInt = this.clampSizeField(this.compressedSize)
        val uncompressedSize: UInt = this.clampSizeField(this.uncompressedSize)
        val extraFieldLength: UShort = when (val tryResult = UShort.tryFrom(this.extraFieldLen()).mapErr({ ZipError.InvalidArchive("Extra data field is too large") })) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
        val lastModifiedTime = (this.lastModifiedTime ?: DateTime.defaultForWrite())
        return Result.Ok(ZipLocalEntryBlock(magic = ZipLocalEntryBlock.MAGIC, versionMadeBy = this.versionNeeded(), flags = this.flags(), compressionMethod = this.compressionMethod.serializeToU16(), lastModTime = lastModifiedTime.timepart(), lastModDate = lastModifiedTime.datepart(), crc32 = this.crc32, compressedSize = compressedSize, uncompressedSize = uncompressedSize, fileNameLength = UShort.tryFrom(this.fileNameRaw.size).unwrap(), extraFieldLength = extraFieldLength))
    }

    public open fun block(): ZipResult<ZipCentralEntryBlock> {
        val extraFieldLen: UShort = UShort.tryFrom(this.extraFieldLen()).unwrap()
        val centralExtraFieldLen: UShort = UShort.tryFrom(this.centralExtraFieldLen()).unwrap()
        val lastModifiedTime = (this.lastModifiedTime ?: DateTime.defaultForWrite())
        val versionToExtract = this.versionNeeded()
        val versionMadeBy = (this.versionMadeBy.toUShort()).max(versionToExtract)
        return Result.Ok(ZipCentralEntryBlock(magic = ZipCentralEntryBlock.MAGIC, versionMadeBy = (((this.system.toUShort()).toUInt() shl 8).toUShort()) or versionMadeBy, versionToExtract = versionToExtract, flags = this.flags(), compressionMethod = this.compressionMethod.serializeToU16(), lastModTime = lastModifiedTime.timepart(), lastModDate = lastModifiedTime.datepart(), crc32 = this.crc32, compressedSize = UInt.tryFrom(this.compressedSize.min(ZIP64_BYTES_THR.toULong())).unwrap(), uncompressedSize = UInt.tryFrom(this.uncompressedSize.min(ZIP64_BYTES_THR.toULong())).unwrap(), fileNameLength = UShort.tryFrom(this.fileNameRaw.size).unwrap(), extraFieldLength = when (val tryResult = run { val optRecv0 = extraFieldLen.checkedAdd(centralExtraFieldLen); val optErr0 = ZipError.InvalidArchive("Extra field length in central directory exceeds 64KiB"); if (optRecv0 != null) Result.Ok<UShort, ZipError>(optRecv0) else Result.Err<UShort, ZipError>(optErr0) }) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }, fileCommentLength = UShort.tryFrom(this.fileComment.length).unwrap(), diskNumber = 0u.toUShort(), internalFileAttributes = 0u.toUShort(), externalFileAttributes = this.externalAttributes, offset = UInt.tryFrom(this.headerStart.min(ZIP64_BYTES_THR.toULong())).unwrap()))
    }

    public open fun zip64ExtraFieldBlock(): Zip64ExtraFieldBlock? = Zip64ExtraFieldBlock.maybeNew(this.largeFile, this.uncompressedSize, this.compressedSize, this.headerStart)

    public companion object {
        public operator fun invoke(
            system: System,
            versionMadeBy: UByte,
            encrypted: Boolean,
            isUtf8: Boolean,
            usingDataDescriptor: Boolean,
            compressionMethod: CompressionMethod,
            compressionLevel: Long?,
            lastModifiedTime: DateTime?,
            crc32: UInt,
            compressedSize: ULong,
            uncompressedSize: ULong,
            fileName: String,
            fileNameRaw: List<UByte>,
            extraField: Vec<UByte, Global>?,
            centralExtraField: Vec<UByte, Global>?,
            fileComment: String,
            headerStart: ULong,
            extraDataStart: ULong?,
            centralHeaderStart: ULong,
            dataStart: OnceLock<ULong>,
            externalAttributes: UInt,
            largeFile: Boolean,
            aesMode: Triple<AesMode, AesVendorVersion, CompressionMethod>?,
            aesExtraDataStart: ULong,
            extraFields: Vec<ExtraField, Global>,
        ): ZipFileData = ZipFileData(
            system = system,
            versionMadeBy = versionMadeBy,
            encrypted = encrypted,
            isUtf8 = isUtf8,
            usingDataDescriptor = usingDataDescriptor,
            compressionMethod = compressionMethod,
            compressionLevel = compressionLevel,
            lastModifiedTime = lastModifiedTime,
            crc32 = crc32,
            compressedSize = compressedSize,
            uncompressedSize = uncompressedSize,
            fileName = fileName,
            fileNameRaw = fileNameRaw,
            extraFieldCtorArg = extraField,
            centralExtraFieldCtorArg = centralExtraField,
            fileComment = fileComment,
            headerStart = headerStart,
            extraDataStart = extraDataStart,
            centralHeaderStart = centralHeaderStart,
            dataStart = dataStart,
            externalAttributes = externalAttributes,
            largeFile = largeFile,
            aesMode = aesMode,
            aesExtraDataStart = aesExtraDataStart,
            extraFieldsCtorArg = extraFields,
        )

        public fun default(): ZipFileData = ZipFileData(null as System, 0u, false, false, false, CompressionMethod.default(), null, null, 0u, 0uL, 0uL, "", emptyList(), null, null, "", 0uL, null, 0uL, null as OnceLock<ULong>, 0u, false, null, 0uL, Vec.new())

        public fun <S, T : FileOptionExtension> initializeLocalBlock(name: S, options: FileOptions<T>, rawValues: ZipRawValues, headerStart: ULong, extraDataStart: ULong?, aesExtraDataStart: ULong, compressionMethod: CompressionMethod, aesMode: Triple<AesMode, AesVendorVersion, CompressionMethod>?, extraField: List<UByte>): ZipFileData where S : ToString {
            val permissions = (options.permissions ?: 33188u)
            val fileName: String = name.toRustString().intoBoxedStr()
            val fileNameRaw: List<UByte> = ArrayDeque(fileName.encodeToByteArray().map { it.toUByte() }).toMutableList()
            val localBlock = ZipFileData(system = System.Unix, versionMadeBy = DEFAULT_VERSION, encrypted = options.encryptWith != null, usingDataDescriptor = false, isUtf8 = !fileName.isAscii(), compressionMethod = compressionMethod, compressionLevel = options.compressionLevel, lastModifiedTime = options.lastModifiedTime, crc32 = rawValues.crc32, compressedSize = rawValues.compressedSize, uncompressedSize = rawValues.uncompressedSize, fileName = fileName, fileNameRaw = fileNameRaw, extraField = Vec.from(extraField).into(), centralExtraField = options.extendedOptions.centralExtraData(), fileComment = RustAllocString.withCapacity(0).intoBoxedStr(), headerStart = headerStart, dataStart = OnceLock.new(), centralHeaderStart = 0uL, externalAttributes = permissions shl 16, largeFile = options.largeFile, aesMode = aesMode, extraFields = Vec.new(), extraDataStart = extraDataStart, aesExtraDataStart = aesExtraDataStart)
            localBlock.versionMadeBy = localBlock.versionNeeded().toUByte()
            return localBlock
        }

        public fun <R : Read<R>> fromLocalBlock(block: ZipLocalEntryBlock, reader: R): ZipResult<ZipFileData> {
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
            val encrypted: Boolean = flags and 1u.toUShort() == 1u.toUShort()
            if (encrypted) {
                return Result.Err(ZipError.UnsupportedArchive("Encrypted files are not supported"))
            }
            // Note: these were previously incorrect: add testing!
            // flags & (1 << 3) != 0
            val usingDataDescriptor: Boolean = flags and (((1u.toUShort()).toUInt() shl 3).toUShort()) == ((1u.toUShort()).toUInt() shl 3).toUShort()
            if (usingDataDescriptor) {
                return Result.Err(ZipError.UnsupportedArchive("The file length is not available in the local header"))
            }
            // flags & (1 << 1) != 0
            val isUtf8: Boolean = flags and (((1u.toUShort()).toUInt() shl 11).toUShort()) != 0u.toUShort()
            val compressionMethod1 = CompressionMethod.parseFromU16(compressionMethod)
            val fileNameLength1: Int = fileNameLength.toInt()
            val extraFieldLength1: Int = extraFieldLength.toInt()
            val fileNameRaw = Vec.fromElem(0u.toUByte(), fileNameLength1)
            when (val tryResult = reader.readExact(fileNameRaw)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            val extraField = Vec.fromElem(0u.toUByte(), extraFieldLength1)
            when (val tryResult = reader.readExact(extraField)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
            val fileName: String =
                when (isUtf8) {
                    true -> RustAllocString.fromUtf8Lossy(fileNameRaw).into()
                    false -> fileNameRaw.clone().fromCp437().into()
                }
            val system: UByte = ((versionMadeBy.toUInt() shr 8).toUShort()).tryInto().unwrap()
            return Result.Ok(ZipFileData(system = System.from(system), versionMadeBy = versionMadeBy.toUByte(), encrypted = encrypted, usingDataDescriptor = usingDataDescriptor, isUtf8 = isUtf8, compressionMethod = compressionMethod1, compressionLevel = null, lastModifiedTime = DateTime.tryFromMsdos(lastModDate, lastModTime).ok(), crc32 = crc32, compressedSize = compressedSize.toULong(), uncompressedSize = uncompressedSize.toULong(), fileName = fileName, fileNameRaw = fileNameRaw.into(), extraField = extraField, centralExtraField = null, fileComment = RustAllocString.withCapacity(0).intoBoxedStr(), headerStart = 0uL, dataStart = OnceLock.new(), centralHeaderStart = 0uL, externalAttributes = 0u, largeFile = false, aesMode = null, extraFields = Vec.new(), extraDataStart = null, aesExtraDataStart = 0uL))
        }
    }
}

public open class ZipCentralEntryBlock(
    internal var magic: Magic,
    public var versionMadeBy: UShort,
    public var versionToExtract: UShort,
    public var flags: UShort,
    public var compressionMethod: UShort,
    public var lastModTime: UShort,
    public var lastModDate: UShort,
    public var crc32: UInt,
    public var compressedSize: UInt,
    public var uncompressedSize: UInt,
    public var fileNameLength: UShort,
    public var extraFieldLength: UShort,
    public var fileCommentLength: UShort,
    public var diskNumber: UShort,
    public var internalFileAttributes: UShort,
    public var externalFileAttributes: UInt,
    public var offset: UInt,
) : Pod<ZipCentralEntryBlock>, FixedSizeBlock<ZipCentralEntryBlock> {
    public open fun clone(): ZipCentralEntryBlock = ZipCentralEntryBlock(magic, versionMadeBy, versionToExtract, flags, compressionMethod, lastModTime, lastModDate, crc32, compressedSize, uncompressedSize, fileNameLength, extraFieldLength, fileCommentLength, diskNumber, internalFileAttributes, externalFileAttributes, offset)

    override fun toString(): String = "ZipCentralEntryBlock(magic=$magic, versionMadeBy=$versionMadeBy, versionToExtract=$versionToExtract, flags=$flags, compressionMethod=$compressionMethod, lastModTime=$lastModTime, lastModDate=$lastModDate, crc32=$crc32, compressedSize=$compressedSize, uncompressedSize=$uncompressedSize, fileNameLength=$fileNameLength, extraFieldLength=$extraFieldLength, fileCommentLength=$fileCommentLength, diskNumber=$diskNumber, internalFileAttributes=$internalFileAttributes, externalFileAttributes=$externalFileAttributes, offset=$offset)"

    public override val MAGIC: Magic
        get() = Companion.MAGIC

    public override fun magic(): Magic = this.magic

    public override val WRONG_MAGIC_ERROR: ZipError
        get() = Companion.WRONG_MAGIC_ERROR

    init {
        toAndFromLe(Pair(magic, Magic), Pair(versionMadeBy, u16), Pair(versionToExtract, u16), Pair(flags, u16), Pair(compressionMethod, u16), Pair(lastModTime, u16), Pair(lastModDate, u16), Pair(crc32, u32), Pair(compressedSize, u32), Pair(uncompressedSize, u32), Pair(fileNameLength, u16), Pair(extraFieldLength, u16), Pair(fileCommentLength, u16), Pair(diskNumber, u16), Pair(internalFileAttributes, u16), Pair(externalFileAttributes, u32), Pair(offset, u32))
    }

    public companion object {
        public val MAGIC: Magic = Magic.CENTRAL_DIRECTORY_HEADER_SIGNATURE

        public val WRONG_MAGIC_ERROR: ZipError = ZipError.InvalidArchive("Invalid Central Directory header")
    }
}

public open class ZipLocalEntryBlock(
    internal var magic: Magic,
    public var versionMadeBy: UShort,
    public var flags: UShort,
    public var compressionMethod: UShort,
    public var lastModTime: UShort,
    public var lastModDate: UShort,
    public var crc32: UInt,
    public var compressedSize: UInt,
    public var uncompressedSize: UInt,
    public var fileNameLength: UShort,
    public var extraFieldLength: UShort,
) : Pod<ZipLocalEntryBlock>, FixedSizeBlock<ZipLocalEntryBlock> {
    public open fun clone(): ZipLocalEntryBlock = ZipLocalEntryBlock(magic, versionMadeBy, flags, compressionMethod, lastModTime, lastModDate, crc32, compressedSize, uncompressedSize, fileNameLength, extraFieldLength)

    override fun toString(): String = "ZipLocalEntryBlock(magic=$magic, versionMadeBy=$versionMadeBy, flags=$flags, compressionMethod=$compressionMethod, lastModTime=$lastModTime, lastModDate=$lastModDate, crc32=$crc32, compressedSize=$compressedSize, uncompressedSize=$uncompressedSize, fileNameLength=$fileNameLength, extraFieldLength=$extraFieldLength)"

    public override val MAGIC: Magic
        get() = Companion.MAGIC

    public override fun magic(): Magic = this.magic

    public override val WRONG_MAGIC_ERROR: ZipError
        get() = Companion.WRONG_MAGIC_ERROR

    init {
        toAndFromLe(Pair(magic, Magic), Pair(versionMadeBy, u16), Pair(flags, u16), Pair(compressionMethod, u16), Pair(lastModTime, u16), Pair(lastModDate, u16), Pair(crc32, u32), Pair(compressedSize, u32), Pair(uncompressedSize, u32), Pair(fileNameLength, u16), Pair(extraFieldLength, u16))
    }

    public companion object {
        public val MAGIC: Magic = Magic.LOCAL_FILE_HEADER_SIGNATURE

        public val WRONG_MAGIC_ERROR: ZipError = ZipError.InvalidArchive("Invalid local file header")
    }
}

public open class Zip64ExtraFieldBlock(
    public var magic: ExtraFieldMagic,
    public var size: UShort,
    public var uncompressedSize: ULong?,
    public var compressedSize: ULong?,
    public var headerStart: ULong?,
) {
    public open fun clone(): Zip64ExtraFieldBlock = Zip64ExtraFieldBlock(magic, size, uncompressedSize, compressedSize, headerStart)

    override fun toString(): String = "Zip64ExtraFieldBlock(magic=$magic, size=$size, uncompressedSize=$uncompressedSize, compressedSize=$compressedSize, headerStart=$headerStart)"

    public open fun fullSize(): Int {
        check(this.size > 0u.toUShort())
        return this.size + sizeOf<ExtraFieldMagic>(typeLayoutT = UnresolvedTypeLayout<ExtraFieldMagic>()) + sizeOf<UShort>(typeLayoutT = PrimitiveLayouts.U16)
    }

    public open fun serialize(): List<UByte> {
        val magic = this.magic
        val size = this.size
        val uncompressedSize = this.uncompressedSize
        val compressedSize = this.compressedSize
        val headerStart = this.headerStart
        val fullSize = this.fullSize()
        val ret = Vec.withCapacity<UByte>(fullSize)
        ret.extend(magic.toLeBytes())
        ret.extend(UShort.toLeBytes(size))
        if (uncompressedSize != null) {
            val uncompressedSize1 = uncompressedSize
            ret.extend(ULong.toLeBytes(uncompressedSize1))
        }
        if (compressedSize != null) {
            val compressedSize1 = compressedSize
            ret.extend(ULong.toLeBytes(compressedSize1))
        }
        if (headerStart != null) {
            val headerStart1 = headerStart
            ret.extend(ULong.toLeBytes(headerStart1))
        }
        check(ret.len() == fullSize)
        return ret.intoBoxedSlice()
    }

    public companion object {
        public fun maybeNew(largeFile: Boolean, uncompressedSize: ULong, compressedSize: ULong, headerStart: ULong): Zip64ExtraFieldBlock? {
            var size: UShort = 0u.toUShort()
            val uncompressedSize1 =
                if (uncompressedSize >= ZIP64_BYTES_THR || largeFile) {
                    size += sizeOf<ULong>(typeLayoutT = PrimitiveLayouts.U64).toUShort()
                    uncompressedSize
                } else {
                    null
                }
            val compressedSize1 =
                if (compressedSize >= ZIP64_BYTES_THR || largeFile) {
                    size += sizeOf<ULong>(typeLayoutT = PrimitiveLayouts.U64).toUShort()
                    compressedSize
                } else {
                    null
                }
            val headerStart1 =
                if (headerStart >= ZIP64_BYTES_THR) {
                    size += sizeOf<ULong>(typeLayoutT = PrimitiveLayouts.U64).toUShort()
                    headerStart
                } else {
                    null
                }
            if (size == 0u.toUShort()) {
                return null
            }
            return Zip64ExtraFieldBlock(magic = ExtraFieldMagic.ZIP64_EXTRA_FIELD_TAG, size = size, uncompressedSize = uncompressedSize1, compressedSize = compressedSize1, headerStart = headerStart1)
        }
    }
}

/**
 * The encryption specification used to encrypt a file with AES.
 *
 * According to the [specification](https://www.winzip.com/win/en/aesInfo.html#winzip11) AE-2
 * does not make use of the CRC check.
 */
public sealed class AesVendorVersion(
    public val value: UShort,
) {
    public data object Ae1 : AesVendorVersion(0x0001u.toUShort())
    public data object Ae2 : AesVendorVersion(0x0002u.toUShort())

    public fun toByte(): Byte = value.toByte()

    public fun toUByte(): UByte = value.toUByte()

    public fun toShort(): Short = value.toShort()

    public fun toUShort(): UShort = value

    public fun toInt(): Int = value.toInt()

    public fun toUInt(): UInt = value.toUInt()

    public fun toLong(): Long = value.toLong()

    public fun toULong(): ULong = value.toULong()

    public companion object {
        public fun typeLayout(): TypeLayout<AesVendorVersion> =
            TransparentTypeLayout<AesVendorVersion, UShort>(PrimitiveLayouts.U16, { discriminant ->
                when (discriminant) {
                    AesVendorVersion.Ae1.value -> AesVendorVersion.Ae1
                    AesVendorVersion.Ae2.value -> AesVendorVersion.Ae2
                    else -> throw IllegalArgumentException("Invalid AesVendorVersion discriminant: " + discriminant)
                }
            }, { it.value })
    }
}

/**
 * AES variant used.
 */
public sealed class AesMode(
    public val value: UByte,
) {
    /**
     * 128-bit AES encryption.
     */
    public data object Aes128 : AesMode(0x01u.toUByte())
    /**
     * 192-bit AES encryption.
     */
    public data object Aes192 : AesMode(0x02u.toUByte())
    /**
     * 256-bit AES encryption.
     */
    public data object Aes256 : AesMode(0x03u.toUByte())

    public fun rustEquals(other: AesMode): Boolean = this == other

    public fun toByte(): Byte = value.toByte()

    public fun toUByte(): UByte = value

    public fun toShort(): Short = value.toShort()

    public fun toUShort(): UShort = value.toUShort()

    public fun toInt(): Int = value.toInt()

    public fun toUInt(): UInt = value.toUInt()

    public fun toLong(): Long = value.toLong()

    public fun toULong(): ULong = value.toULong()

    public companion object {
        public fun typeLayout(): TypeLayout<AesMode> =
            TransparentTypeLayout<AesMode, UByte>(PrimitiveLayouts.U8, { discriminant ->
                when (discriminant) {
                    AesMode.Aes128.value -> AesMode.Aes128
                    AesMode.Aes192.value -> AesMode.Aes192
                    AesMode.Aes256.value -> AesMode.Aes256
                    else -> throw IllegalArgumentException("Invalid AesMode discriminant: " + discriminant)
                }
            }, { it.value })
    }
}
