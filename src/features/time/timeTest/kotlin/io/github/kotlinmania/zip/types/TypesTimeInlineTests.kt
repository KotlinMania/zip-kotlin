// port-lint: tests types.rs
package io.github.kotlinmania.zip.types

import io.github.kotlinmania.time.OffsetDateTime
import io.github.kotlinmania.time.formatdescription.wellknown.Rfc3339
import io.github.kotlinmania.time.macros.datetime

// Types that specify what is contained in a ZIP.

public class TypesTimeInlineTests {
    @kotlin.test.Test
    public fun datetimeTryFromOffsetDatetime() {
        // 2018-11-17 10:38:30
        val dt = DateTime.tryFrom(datetime(2018, 11, 17, 10, 38, 30, UTC)).unwrap()
        check(dt.year() == 2018u.toUShort())
        check(dt.month() == 11u.toUByte())
        check(dt.day() == 17u.toUByte())
        check(dt.hour() == 10u.toUByte())
        check(dt.minute() == 38u.toUByte())
        check(dt.second() == 30u.toUByte())
    }

    @kotlin.test.Test
    public fun datetimeTryFromBounds() {
        // 1979-12-31 23:59:59
        check(DateTime.tryFrom(datetime(1979, 12, 31, 23, 59, 59, UTC)).isErr())
        // 1980-01-01 00:00:00
        check(DateTime.tryFrom(datetime(1980, 1, 1, 0, 0, 0, UTC)).isOk())
        // 2107-12-31 23:59:59
        check(DateTime.tryFrom(datetime(2107, 12, 31, 23, 59, 59, UTC)).isOk())
        // 2108-01-01 00:00:00
        check(DateTime.tryFrom(datetime(2108, 1, 1, 0, 0, 0, UTC)).isErr())
    }

    @kotlin.test.Test
    public fun offsetDatetimeTryFromDatetime() {
        // 2018-11-17 10:38:30 UTC
        val dt = OffsetDateTime.tryFrom(DateTime.tryFromMsdos(0x4D71u.toUShort(), 0x54CFu.toUShort()).unwrap()).unwrap()
        check(dt == datetime(2018, 11, 17, 10, 38, 30, UTC))
    }

    @kotlin.test.Test
    public fun offsetDatetimeTryFromBounds() {
        // 1980-00-00 00:00:00
        check(OffsetDateTime.tryFrom(DateTime.fromMsdosUnchecked(0x0000u.toUShort(), 0x0000u.toUShort())).isErr())
        // 2107-15-31 31:63:62
        check(OffsetDateTime.tryFrom(DateTime.fromMsdosUnchecked(0xFFFFu.toUShort(), 0xFFFFu.toUShort())).isErr())
    }

    @kotlin.test.Test
    public fun timeAtJanuary() {
        // 2020-01-01 00:00:00
        val clock = OffsetDateTime.fromUnixTimestamp(1577836800L).unwrap()
        check(DateTime.tryFrom(clock).isOk())
    }
}
