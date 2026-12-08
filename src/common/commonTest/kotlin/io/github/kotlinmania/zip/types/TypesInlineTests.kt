// port-lint: tests types.rs
package io.github.kotlinmania.zip.types

import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.new
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.cmp.Ordering
import io.github.kotlinmania.rustlang.core.cmp.Ordering.Equal
import io.github.kotlinmania.rustlang.core.cmp.cmp
import io.github.kotlinmania.rustlang.core.convert.num.from
import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.rustlang.std.sync.oncelock.OnceLock
import io.github.kotlinmania.time.OffsetDateTime
import io.github.kotlinmania.time.formatdescription.wellknown.Rfc3339
import io.github.kotlinmania.time.macros.datetime
import io.github.kotlinmania.zip.compression.CompressionMethod

// Types that specify what is contained in a ZIP.

public class TypesInlineTests {
    @kotlin.test.Test
    public fun system() {
        check(UByte.from(System.Dos) == 0u.toUByte())
        check(System.Dos.value.toUByte() == 0u.toUByte())
        check(System.Unix.value.toUByte() == 3u.toUByte())
        check(UByte.from(System.Unix) == 3u.toUByte())
        check(System.from(0u.toUByte()) == System.Dos)
        check(System.from(3u.toUByte()) == System.Unix)
        check(UByte.from(System.Unknown) == 4u.toUByte())
        check(System.Unknown.value.toUByte() == 4u.toUByte())
    }

    @kotlin.test.Test
    public fun sanitize() {
        val fileName = RustAllocString.from("/path/../../../../etc/./passwd\u0000/etc/shadow")
        val data = ZipFileData(system = System.Dos, versionMadeBy = 0u.toUByte(), encrypted = false, usingDataDescriptor = false, isUtf8 = true, compressionMethod = CompressionMethod.Stored, compressionLevel = null, lastModifiedTime = null, crc32 = 0u, compressedSize = 0uL, uncompressedSize = 0uL, fileName = fileName.clone().intoBoxedStr(), fileNameRaw = fileName.intoBytes().intoBoxedSlice(), extraField = null, centralExtraField = null, fileComment = RustAllocString.withCapacity(0).intoBoxedStr(), headerStart = 0uL, extraDataStart = null, dataStart = OnceLock.new(), centralHeaderStart = 0uL, externalAttributes = 0u, largeFile = false, aesMode = null, aesExtraDataStart = 0uL, extraFields = Vec.new())
        check(data.fileNameSanitized() == PathBuf.from("path/etc/passwd"))
    }

    @kotlin.test.Test
    public fun datetimeDefault() {
        val dt = DateTime.default()
        check(dt.timepart() == 0u.toUShort())
        check(dt.datepart() == 0x21u.toUShort())
    }

    @kotlin.test.Test
    public fun datetimeMax() {
        val dt = DateTime.fromDateAndTime(2107u.toUShort(), 12u.toUByte(), 31u.toUByte(), 23u.toUByte(), 59u.toUByte(), 58u.toUByte()).unwrap()
        check(dt.timepart() == 0xBF7Du.toUShort())
        check(dt.datepart() == 0xFF9Fu.toUShort())
    }

    @kotlin.test.Test
    public fun datetimeEquality() {
        val dt = DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 17u.toUByte(), 10u.toUByte(), 38u.toUByte(), 30u.toUByte()).unwrap()
        check(dt == DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 17u.toUByte(), 10u.toUByte(), 38u.toUByte(), 30u.toUByte()).unwrap())
        check(dt != DateTime.default())
    }

    @kotlin.test.Test
    public fun datetimeOrder() {
        val dt = DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 17u.toUByte(), 10u.toUByte(), 38u.toUByte(), 30u.toUByte()).unwrap()
        check(dt.cmp(DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 17u.toUByte(), 10u.toUByte(), 38u.toUByte(), 30u.toUByte()).unwrap()) == Ordering.Equal)
        // year
        check(dt < DateTime.fromDateAndTime(2019u.toUShort(), 11u.toUByte(), 17u.toUByte(), 10u.toUByte(), 38u.toUByte(), 30u.toUByte()).unwrap())
        check(dt > DateTime.fromDateAndTime(2017u.toUShort(), 11u.toUByte(), 17u.toUByte(), 10u.toUByte(), 38u.toUByte(), 30u.toUByte()).unwrap())
        // month
        check(dt < DateTime.fromDateAndTime(2018u.toUShort(), 12u.toUByte(), 17u.toUByte(), 10u.toUByte(), 38u.toUByte(), 30u.toUByte()).unwrap())
        check(dt > DateTime.fromDateAndTime(2018u.toUShort(), 10u.toUByte(), 17u.toUByte(), 10u.toUByte(), 38u.toUByte(), 30u.toUByte()).unwrap())
        // day
        check(dt < DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 18u.toUByte(), 10u.toUByte(), 38u.toUByte(), 30u.toUByte()).unwrap())
        check(dt > DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 16u.toUByte(), 10u.toUByte(), 38u.toUByte(), 30u.toUByte()).unwrap())
        // hour
        check(dt < DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 17u.toUByte(), 11u.toUByte(), 38u.toUByte(), 30u.toUByte()).unwrap())
        check(dt > DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 17u.toUByte(), 9u.toUByte(), 38u.toUByte(), 30u.toUByte()).unwrap())
        // minute
        check(dt < DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 17u.toUByte(), 10u.toUByte(), 39u.toUByte(), 30u.toUByte()).unwrap())
        check(dt > DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 17u.toUByte(), 10u.toUByte(), 37u.toUByte(), 30u.toUByte()).unwrap())
        // second
        check(dt < DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 17u.toUByte(), 10u.toUByte(), 38u.toUByte(), 32u.toUByte()).unwrap())
        check(dt.cmp(DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 17u.toUByte(), 10u.toUByte(), 38u.toUByte(), 31u.toUByte()).unwrap()) == Ordering.Equal)
        check(dt > DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 17u.toUByte(), 10u.toUByte(), 38u.toUByte(), 29u.toUByte()).unwrap())
        check(dt > DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 17u.toUByte(), 10u.toUByte(), 38u.toUByte(), 28u.toUByte()).unwrap())
    }

    @kotlin.test.Test
    public fun datetimeDisplay() {
        check(RustAllocString.from("${DateTime.default()}") == "1980-01-01 00:00:00")
        check(RustAllocString.from("${DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 17u.toUByte(), 10u.toUByte(), 38u.toUByte(), 30u.toUByte()).unwrap()}") == "2018-11-17 10:38:30")
        check(RustAllocString.from("${DateTime.fromDateAndTime(2107u.toUShort(), 12u.toUByte(), 31u.toUByte(), 23u.toUByte(), 59u.toUByte(), 58u.toUByte()).unwrap()}") == "2107-12-31 23:59:58")
    }

    @kotlin.test.Test
    public fun datetimeBounds() {
        check(DateTime.fromDateAndTime(2000u.toUShort(), 1u.toUByte(), 1u.toUByte(), 23u.toUByte(), 59u.toUByte(), 60u.toUByte()).isOk())
        check(DateTime.fromDateAndTime(2000u.toUShort(), 1u.toUByte(), 1u.toUByte(), 24u.toUByte(), 0u.toUByte(), 0u.toUByte()).isErr())
        check(DateTime.fromDateAndTime(2000u.toUShort(), 1u.toUByte(), 1u.toUByte(), 0u.toUByte(), 60u.toUByte(), 0u.toUByte()).isErr())
        check(DateTime.fromDateAndTime(2000u.toUShort(), 1u.toUByte(), 1u.toUByte(), 0u.toUByte(), 0u.toUByte(), 61u.toUByte()).isErr())
        check(DateTime.fromDateAndTime(2107u.toUShort(), 12u.toUByte(), 31u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isOk())
        check(DateTime.fromDateAndTime(1980u.toUShort(), 1u.toUByte(), 1u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isOk())
        check(DateTime.fromDateAndTime(1979u.toUShort(), 1u.toUByte(), 1u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isErr())
        check(DateTime.fromDateAndTime(1980u.toUShort(), 0u.toUByte(), 1u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isErr())
        check(DateTime.fromDateAndTime(1980u.toUShort(), 1u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isErr())
        check(DateTime.fromDateAndTime(2108u.toUShort(), 12u.toUByte(), 31u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isErr())
        check(DateTime.fromDateAndTime(2107u.toUShort(), 13u.toUByte(), 31u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isErr())
        check(DateTime.fromDateAndTime(2107u.toUShort(), 12u.toUByte(), 32u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isErr())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 1u.toUByte(), 31u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isOk())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 2u.toUByte(), 28u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isOk())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 2u.toUByte(), 29u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isErr())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 3u.toUByte(), 31u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isOk())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 4u.toUByte(), 30u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isOk())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 4u.toUByte(), 31u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isErr())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 5u.toUByte(), 31u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isOk())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 6u.toUByte(), 30u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isOk())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 6u.toUByte(), 31u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isErr())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 7u.toUByte(), 31u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isOk())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 8u.toUByte(), 31u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isOk())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 9u.toUByte(), 30u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isOk())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 9u.toUByte(), 31u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isErr())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 10u.toUByte(), 31u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isOk())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 30u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isOk())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 11u.toUByte(), 31u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isErr())
        check(DateTime.fromDateAndTime(2018u.toUShort(), 12u.toUByte(), 31u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isOk())
        // leap year: divisible by 4
        check(DateTime.fromDateAndTime(2024u.toUShort(), 2u.toUByte(), 29u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isOk())
        // leap year: divisible by 100 and by 400
        check(DateTime.fromDateAndTime(2000u.toUShort(), 2u.toUByte(), 29u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isOk())
        // common year: divisible by 100 but not by 400
        check(DateTime.fromDateAndTime(2100u.toUShort(), 2u.toUByte(), 29u.toUByte(), 0u.toUByte(), 0u.toUByte(), 0u.toUByte()).isErr())
    }

    @kotlin.test.Test
    public fun timeConversion() {
        val dt = DateTime.tryFromMsdos(0x4D71u.toUShort(), 0x54CFu.toUShort()).unwrap()
        check(dt.year() == 2018u.toUShort())
        check(dt.month() == 11u.toUByte())
        check(dt.day() == 17u.toUByte())
        check(dt.hour() == 10u.toUByte())
        check(dt.minute() == 38u.toUByte())
        check(dt.second() == 30u.toUByte())
        val dt1 = DateTime.tryFrom(Pair(0x4D71, 0x54CF)).unwrap()
        check(dt1.year() == 2018u.toUShort())
        check(dt1.month() == 11u.toUByte())
        check(dt1.day() == 17u.toUByte())
        check(dt1.hour() == 10u.toUByte())
        check(dt1.minute() == 38u.toUByte())
        check(dt1.second() == 30u.toUByte())
        check(dt1.toTime().unwrap().format(Rfc3339).unwrap() == "2018-11-17T10:38:30Z")
        check(Pair.from(dt1) == Pair(0x4D71, 0x54CF))
    }

    @kotlin.test.Test
    public fun timeOutOfBounds() {
        val dt = DateTime.fromMsdosUnchecked(0xFFFFu.toUShort(), 0xFFFFu.toUShort())
        check(dt.year() == 2107u.toUShort())
        check(dt.month() == 15u.toUByte())
        check(dt.day() == 31u.toUByte())
        check(dt.hour() == 31u.toUByte())
        check(dt.minute() == 63u.toUByte())
        check(dt.second() == 62u.toUByte())
        check(dt.toTime().isErr())
        val dt1 = DateTime.fromMsdosUnchecked(0x0000u.toUShort(), 0x0000u.toUShort())
        check(dt1.year() == 1980u.toUShort())
        check(dt1.month() == 0u.toUByte())
        check(dt1.day() == 0u.toUByte())
        check(dt1.hour() == 0u.toUByte())
        check(dt1.minute() == 0u.toUByte())
        check(dt1.second() == 0u.toUByte())
        check(dt1.toTime().isErr())
    }
}
