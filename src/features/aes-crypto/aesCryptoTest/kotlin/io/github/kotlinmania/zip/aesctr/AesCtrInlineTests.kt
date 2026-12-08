// port-lint: tests aes_ctr.rs
package io.github.kotlinmania.zip.aesctr

import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.convert.AsRef
import io.github.kotlinmania.zip.BlockEncrypt
import io.github.kotlinmania.zip.KeyInit

// A counter mode (CTR) for AES to work with the encryption used in zip files.
//
// This was implemented since the zip specification requires the mode to not use a nonce and uses a
// different byte order (little endian) than NIST (big endian).
// See [AesCtrZipKeyStream] for more information.

/**
 * Checks whether `cryptInPlace` produces the correct plaintext after one use and yields the
 * cipertext again after applying it again.
 */
internal fun <Key, Cipher, Aes> roundtrip(key: List<UByte>, ciphertext: List<UByte>, expectedPlaintext: List<UByte>, newCipherFn: (Any?) -> Any?) where Aes : AesKind<Key, Cipher>, Cipher : KeyInit, Cipher : BlockEncrypt, Key : AsRef<List<UByte>> {
    val keyStream = AesCtrZipKeyStream.new<Aes>(key, newCipherFn)
    val plaintext = Vec.from(ciphertext).intoBoxedSlice()
    keyStream.cryptInPlace(plaintext)
    check(plaintext == expectedPlaintext)
    // Round-tripping should yield the ciphertext again.
    val keyStream1 = AesCtrZipKeyStream.new<Aes>(key, newCipherFn)
    keyStream1.cryptInPlace(plaintext)
    check(plaintext == ciphertext)
}

public class AesCtrInlineTests {
    @kotlin.test.Test
    public fun newWithWrongKeySize() {
        kotlin.test.assertFails(block = fun() {
            AesCtrZipKeyStream.new<Aes128>(listOf(1u.toUByte(), 2u.toUByte(), 3u.toUByte(), 4u.toUByte(), 5u.toUByte()))
        })
    }

    // The data used in these tests was generated with p7zip without any compression.
    // It's not possible to recreate the exact same data, since a random salt is used for encryption.
    // `7z a - phelloworld - mem = AES256 - mx = 0 aes25640byte.zip 40byteData.txt`
    @kotlin.test.Test
    public fun cryptAes2560Byte() {
        val ciphertext = listOf()
        val expectedPlaintext = listOf()
        val key = listOf(0x0bu.toUByte(), 0xecu.toUByte(), 0x2eu.toUByte(), 0xf2u.toUByte(), 0x46u.toUByte(), 0xf0u.toUByte(), 0x7eu.toUByte(), 0x35u.toUByte(), 0x16u.toUByte(), 0x54u.toUByte(), 0xe0u.toUByte(), 0x98u.toUByte(), 0x10u.toUByte(), 0xb3u.toUByte(), 0x18u.toUByte(), 0x55u.toUByte(), 0x24u.toUByte(), 0xa3u.toUByte(), 0x9eu.toUByte(), 0x0eu.toUByte(), 0x40u.toUByte(), 0xe7u.toUByte(), 0x92u.toUByte(), 0xadu.toUByte(), 0xb2u.toUByte(), 0x8au.toUByte(), 0x48u.toUByte(), 0xf4u.toUByte(), 0x5cu.toUByte(), 0xd0u.toUByte(), 0xc0u.toUByte(), 0x54u.toUByte())
        roundtrip<Aes256>(key, ciphertext, expectedPlaintext, { wArg0 -> Aes256.new(wArg0) })
    }

    @kotlin.test.Test
    public fun cryptAes1285Byte() {
        val ciphertext = listOf(0x98u.toUByte(), 0xa9u.toUByte(), 0x8cu.toUByte(), 0x26u.toUByte(), 0x0eu.toUByte())
        val expectedPlaintext = "asdf\n".encodeToByteArray()
        val key = listOf(0xe0u.toUByte(), 0x25u.toUByte(), 0x7bu.toUByte(), 0x57u.toUByte(), 0x97u.toUByte(), 0x6au.toUByte(), 0xa4u.toUByte(), 0x23u.toUByte(), 0xabu.toUByte(), 0x94u.toUByte(), 0xaau.toUByte(), 0x44u.toUByte(), 0xfdu.toUByte(), 0x47u.toUByte(), 0x4fu.toUByte(), 0xa5u.toUByte())
        roundtrip<Aes128>(key, ciphertext, expectedPlaintext, { wArg0 -> Aes128.new(wArg0) })
    }

    @kotlin.test.Test
    public fun cryptAes1925Byte() {
        val ciphertext = listOf(0x36u.toUByte(), 0x55u.toUByte(), 0x5cu.toUByte(), 0x61u.toUByte(), 0x3cu.toUByte())
        val expectedPlaintext = "asdf\n".encodeToByteArray()
        val key = listOf(0xe4u.toUByte(), 0x4au.toUByte(), 0x88u.toUByte(), 0x52u.toUByte(), 0x8fu.toUByte(), 0xf7u.toUByte(), 0x0bu.toUByte(), 0x81u.toUByte(), 0x7bu.toUByte(), 0x75u.toUByte(), 0xf1u.toUByte(), 0x74u.toUByte(), 0x21u.toUByte(), 0x37u.toUByte(), 0x8cu.toUByte(), 0x90u.toUByte(), 0xadu.toUByte(), 0xbeu.toUByte(), 0x4au.toUByte(), 0x65u.toUByte(), 0xa8u.toUByte(), 0x96u.toUByte(), 0x0eu.toUByte(), 0xccu.toUByte())
        roundtrip<Aes192>(key, ciphertext, expectedPlaintext, { wArg0 -> Aes192.new(wArg0) })
    }

    @kotlin.test.Test
    public fun cryptAes2565Byte() {
        val ciphertext = listOf(0xc2u.toUByte(), 0x47u.toUByte(), 0xc0u.toUByte(), 0xdcu.toUByte(), 0x56u.toUByte())
        val expectedPlaintext = "asdf\n".encodeToByteArray()
        val key = listOf(0x79u.toUByte(), 0x5eu.toUByte(), 0x17u.toUByte(), 0xf2u.toUByte(), 0xc6u.toUByte(), 0x3du.toUByte(), 0x28u.toUByte(), 0x9bu.toUByte(), 0x4bu.toUByte(), 0x4bu.toUByte(), 0xbbu.toUByte(), 0xa9u.toUByte(), 0xbau.toUByte(), 0xc9u.toUByte(), 0xa5u.toUByte(), 0xeeu.toUByte(), 0x3au.toUByte(), 0x4fu.toUByte(), 0x0fu.toUByte(), 0x4bu.toUByte(), 0x29u.toUByte(), 0xbdu.toUByte(), 0xe9u.toUByte(), 0xb8u.toUByte(), 0x41u.toUByte(), 0x9cu.toUByte(), 0x41u.toUByte(), 0xa5u.toUByte(), 0x15u.toUByte(), 0xb2u.toUByte(), 0x86u.toUByte(), 0xabu.toUByte())
        roundtrip<Aes256>(key, ciphertext, expectedPlaintext, { wArg0 -> Aes256.new(wArg0) })
    }

    @kotlin.test.Test
    public fun cryptAes12840Byte() {
        val ciphertext = listOf(0xcfu.toUByte(), 0x72u.toUByte(), 0x6bu.toUByte(), 0xa1u.toUByte(), 0xb2u.toUByte(), 0x0fu.toUByte(), 0xdfu.toUByte(), 0xaau.toUByte(), 0x10u.toUByte(), 0xadu.toUByte(), 0x9cu.toUByte(), 0x7fu.toUByte(), 0x6du.toUByte(), 0x1cu.toUByte(), 0x8du.toUByte(), 0xb5u.toUByte(), 0x16u.toUByte(), 0x7eu.toUByte(), 0xbbu.toUByte(), 0x11u.toUByte(), 0x69u.toUByte(), 0x52u.toUByte(), 0x8cu.toUByte(), 0x89u.toUByte(), 0x80u.toUByte(), 0x32u.toUByte(), 0xaau.toUByte(), 0x76u.toUByte(), 0xa6u.toUByte(), 0x18u.toUByte(), 0x31u.toUByte(), 0x98u.toUByte(), 0xeeu.toUByte(), 0xddu.toUByte(), 0x22u.toUByte(), 0x68u.toUByte(), 0xb7u.toUByte(), 0xe6u.toUByte(), 0x77u.toUByte(), 0xd2u.toUByte())
        val expectedPlaintext = "Lorem ipsum dolor sit amet, consectetur\n".encodeToByteArray()
        val key = listOf(0x43u.toUByte(), 0x2bu.toUByte(), 0x6du.toUByte(), 0xbeu.toUByte(), 0x05u.toUByte(), 0x76u.toUByte(), 0x6cu.toUByte(), 0x9eu.toUByte(), 0xdeu.toUByte(), 0xcau.toUByte(), 0x3bu.toUByte(), 0xf8u.toUByte(), 0xafu.toUByte(), 0x5du.toUByte(), 0x81u.toUByte(), 0xb6u.toUByte())
        roundtrip<Aes128>(key, ciphertext, expectedPlaintext, { wArg0 -> Aes128.new(wArg0) })
    }

    @kotlin.test.Test
    public fun cryptAes19240Byte() {
        val ciphertext = listOf(0xa6u.toUByte(), 0xfcu.toUByte(), 0x52u.toUByte(), 0x79u.toUByte(), 0x2cu.toUByte(), 0x6cu.toUByte(), 0xfeu.toUByte(), 0x68u.toUByte(), 0xb1u.toUByte(), 0xa8u.toUByte(), 0xb3u.toUByte(), 0x07u.toUByte(), 0x52u.toUByte(), 0x8bu.toUByte(), 0x82u.toUByte(), 0xa6u.toUByte(), 0x87u.toUByte(), 0x9cu.toUByte(), 0x72u.toUByte(), 0x42u.toUByte(), 0x3au.toUByte(), 0xf8u.toUByte(), 0xc6u.toUByte(), 0xa9u.toUByte(), 0xc9u.toUByte(), 0xfbu.toUByte(), 0x61u.toUByte(), 0x19u.toUByte(), 0x37u.toUByte(), 0xb9u.toUByte(), 0x56u.toUByte(), 0x62u.toUByte(), 0xf4u.toUByte(), 0xfcu.toUByte(), 0x5eu.toUByte(), 0x7au.toUByte(), 0xddu.toUByte(), 0x55u.toUByte(), 0x0au.toUByte(), 0x48u.toUByte())
        val expectedPlaintext = "Lorem ipsum dolor sit amet, consectetur\n".encodeToByteArray()
        val key = listOf(0xacu.toUByte(), 0x92u.toUByte(), 0x41u.toUByte(), 0xbau.toUByte(), 0xdeu.toUByte(), 0xd9u.toUByte(), 0x02u.toUByte(), 0xfeu.toUByte(), 0x40u.toUByte(), 0x92u.toUByte(), 0x20u.toUByte(), 0xf6u.toUByte(), 0x56u.toUByte(), 0x03u.toUByte(), 0xfeu.toUByte(), 0xaeu.toUByte(), 0x1bu.toUByte(), 0xbau.toUByte(), 0x01u.toUByte(), 0x97u.toUByte(), 0x97u.toUByte(), 0x79u.toUByte(), 0xbbu.toUByte(), 0xa6u.toUByte())
        roundtrip<Aes192>(key, ciphertext, expectedPlaintext, { wArg0 -> Aes192.new(wArg0) })
    }

    @kotlin.test.Test
    public fun cryptAes25640Byte() {
        val ciphertext = listOf(0xa9u.toUByte(), 0x99u.toUByte(), 0xbdu.toUByte(), 0xeau.toUByte(), 0x82u.toUByte(), 0x9bu.toUByte(), 0x8fu.toUByte(), 0x2fu.toUByte(), 0xb7u.toUByte(), 0x52u.toUByte(), 0x2fu.toUByte(), 0x6bu.toUByte(), 0xd8u.toUByte(), 0xf6u.toUByte(), 0xabu.toUByte(), 0x0eu.toUByte(), 0x24u.toUByte(), 0x51u.toUByte(), 0x9eu.toUByte(), 0x18u.toUByte(), 0x0fu.toUByte(), 0xc0u.toUByte(), 0x8fu.toUByte(), 0x54u.toUByte(), 0x15u.toUByte(), 0x80u.toUByte(), 0xaeu.toUByte(), 0xbcu.toUByte(), 0xa0u.toUByte(), 0x5cu.toUByte(), 0x8au.toUByte(), 0x11u.toUByte(), 0x8du.toUByte(), 0x14u.toUByte(), 0x7eu.toUByte(), 0xc5u.toUByte(), 0xb4u.toUByte(), 0xaeu.toUByte(), 0xd3u.toUByte(), 0x37u.toUByte())
        val expectedPlaintext = "Lorem ipsum dolor sit amet, consectetur\n".encodeToByteArray()
        val key = listOf(0x64u.toUByte(), 0x7cu.toUByte(), 0x7au.toUByte(), 0xdeu.toUByte(), 0xf0u.toUByte(), 0xf2u.toUByte(), 0x61u.toUByte(), 0x49u.toUByte(), 0x1cu.toUByte(), 0xf1u.toUByte(), 0xf1u.toUByte(), 0xe3u.toUByte(), 0x37u.toUByte(), 0xfcu.toUByte(), 0xe1u.toUByte(), 0x4du.toUByte(), 0x4au.toUByte(), 0x77u.toUByte(), 0xd4u.toUByte(), 0xebu.toUByte(), 0x9eu.toUByte(), 0x3du.toUByte(), 0x75u.toUByte(), 0xceu.toUByte(), 0x9au.toUByte(), 0x3eu.toUByte(), 0x10u.toUByte(), 0x50u.toUByte(), 0xc2u.toUByte(), 0x07u.toUByte(), 0x36u.toUByte(), 0xb6u.toUByte())
        roundtrip<Aes256>(key, ciphertext, expectedPlaintext, { wArg0 -> Aes256.new(wArg0) })
    }
}
