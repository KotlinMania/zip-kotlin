// port-lint: source cp437.rs
package io.github.kotlinmania.zip.cp437

import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.core.char.fromU32
import io.github.kotlinmania.rustlang.core.str.fromUtf8

// Convert a string in IBM codepage 437 to UTF-8

/**
 * Trait to convert IBM codepage 437 to the target type
 */
public interface FromCp437<out Target> {
    /**
     * Function that does the conversion from cp437.
     * Generally allocations will be avoided if all data falls into the ASCII range.
     */
    public fun fromCp437(): Target
}

public fun List<UByte>.fromCp437(): String =
    if (this.all({ c -> c < 0x80u.toUByte() })) {
        fromUtf8(this).unwrap().into()
    } else {
        RustAllocString.from(this.map({ c -> toChar(c) }).joinToString("")).into()
    }

internal fun toChar(input: UByte): Char {
    val output =
        when (input) {
            in 0x00u.toUByte()..0x7fu.toUByte() -> input.toUInt()
            0x80u.toUByte() -> 0x00c7
            0x81u.toUByte() -> 0x00fc
            0x82u.toUByte() -> 0x00e9
            0x83u.toUByte() -> 0x00e2
            0x84u.toUByte() -> 0x00e4
            0x85u.toUByte() -> 0x00e0
            0x86u.toUByte() -> 0x00e5
            0x87u.toUByte() -> 0x00e7
            0x88u.toUByte() -> 0x00ea
            0x89u.toUByte() -> 0x00eb
            0x8au.toUByte() -> 0x00e8
            0x8bu.toUByte() -> 0x00ef
            0x8cu.toUByte() -> 0x00ee
            0x8du.toUByte() -> 0x00ec
            0x8eu.toUByte() -> 0x00c4
            0x8fu.toUByte() -> 0x00c5
            0x90u.toUByte() -> 0x00c9
            0x91u.toUByte() -> 0x00e6
            0x92u.toUByte() -> 0x00c6
            0x93u.toUByte() -> 0x00f4
            0x94u.toUByte() -> 0x00f6
            0x95u.toUByte() -> 0x00f2
            0x96u.toUByte() -> 0x00fb
            0x97u.toUByte() -> 0x00f9
            0x98u.toUByte() -> 0x00ff
            0x99u.toUByte() -> 0x00d6
            0x9au.toUByte() -> 0x00dc
            0x9bu.toUByte() -> 0x00a2
            0x9cu.toUByte() -> 0x00a3
            0x9du.toUByte() -> 0x00a5
            0x9eu.toUByte() -> 0x20a7
            0x9fu.toUByte() -> 0x0192
            0xa0u.toUByte() -> 0x00e1
            0xa1u.toUByte() -> 0x00ed
            0xa2u.toUByte() -> 0x00f3
            0xa3u.toUByte() -> 0x00fa
            0xa4u.toUByte() -> 0x00f1
            0xa5u.toUByte() -> 0x00d1
            0xa6u.toUByte() -> 0x00aa
            0xa7u.toUByte() -> 0x00ba
            0xa8u.toUByte() -> 0x00bf
            0xa9u.toUByte() -> 0x2310
            0xaau.toUByte() -> 0x00ac
            0xabu.toUByte() -> 0x00bd
            0xacu.toUByte() -> 0x00bc
            0xadu.toUByte() -> 0x00a1
            0xaeu.toUByte() -> 0x00ab
            0xafu.toUByte() -> 0x00bb
            0xb0u.toUByte() -> 0x2591
            0xb1u.toUByte() -> 0x2592
            0xb2u.toUByte() -> 0x2593
            0xb3u.toUByte() -> 0x2502
            0xb4u.toUByte() -> 0x2524
            0xb5u.toUByte() -> 0x2561
            0xb6u.toUByte() -> 0x2562
            0xb7u.toUByte() -> 0x2556
            0xb8u.toUByte() -> 0x2555
            0xb9u.toUByte() -> 0x2563
            0xbau.toUByte() -> 0x2551
            0xbbu.toUByte() -> 0x2557
            0xbcu.toUByte() -> 0x255d
            0xbdu.toUByte() -> 0x255c
            0xbeu.toUByte() -> 0x255b
            0xbfu.toUByte() -> 0x2510
            0xc0u.toUByte() -> 0x2514
            0xc1u.toUByte() -> 0x2534
            0xc2u.toUByte() -> 0x252c
            0xc3u.toUByte() -> 0x251c
            0xc4u.toUByte() -> 0x2500
            0xc5u.toUByte() -> 0x253c
            0xc6u.toUByte() -> 0x255e
            0xc7u.toUByte() -> 0x255f
            0xc8u.toUByte() -> 0x255a
            0xc9u.toUByte() -> 0x2554
            0xcau.toUByte() -> 0x2569
            0xcbu.toUByte() -> 0x2566
            0xccu.toUByte() -> 0x2560
            0xcdu.toUByte() -> 0x2550
            0xceu.toUByte() -> 0x256c
            0xcfu.toUByte() -> 0x2567
            0xd0u.toUByte() -> 0x2568
            0xd1u.toUByte() -> 0x2564
            0xd2u.toUByte() -> 0x2565
            0xd3u.toUByte() -> 0x2559
            0xd4u.toUByte() -> 0x2558
            0xd5u.toUByte() -> 0x2552
            0xd6u.toUByte() -> 0x2553
            0xd7u.toUByte() -> 0x256b
            0xd8u.toUByte() -> 0x256a
            0xd9u.toUByte() -> 0x2518
            0xdau.toUByte() -> 0x250c
            0xdbu.toUByte() -> 0x2588
            0xdcu.toUByte() -> 0x2584
            0xddu.toUByte() -> 0x258c
            0xdeu.toUByte() -> 0x2590
            0xdfu.toUByte() -> 0x2580
            0xe0u.toUByte() -> 0x03b1
            0xe1u.toUByte() -> 0x00df
            0xe2u.toUByte() -> 0x0393
            0xe3u.toUByte() -> 0x03c0
            0xe4u.toUByte() -> 0x03a3
            0xe5u.toUByte() -> 0x03c3
            0xe6u.toUByte() -> 0x00b5
            0xe7u.toUByte() -> 0x03c4
            0xe8u.toUByte() -> 0x03a6
            0xe9u.toUByte() -> 0x0398
            0xeau.toUByte() -> 0x03a9
            0xebu.toUByte() -> 0x03b4
            0xecu.toUByte() -> 0x221e
            0xedu.toUByte() -> 0x03c6
            0xeeu.toUByte() -> 0x03b5
            0xefu.toUByte() -> 0x2229
            0xf0u.toUByte() -> 0x2261
            0xf1u.toUByte() -> 0x00b1
            0xf2u.toUByte() -> 0x2265
            0xf3u.toUByte() -> 0x2264
            0xf4u.toUByte() -> 0x2320
            0xf5u.toUByte() -> 0x2321
            0xf6u.toUByte() -> 0x00f7
            0xf7u.toUByte() -> 0x2248
            0xf8u.toUByte() -> 0x00b0
            0xf9u.toUByte() -> 0x2219
            0xfau.toUByte() -> 0x00b7
            0xfbu.toUByte() -> 0x221a
            0xfcu.toUByte() -> 0x207f
            0xfdu.toUByte() -> 0x00b2
            0xfeu.toUByte() -> 0x25a0
            0xffu.toUByte() -> 0x00a0
        }
    return fromU32(output)!!
}
