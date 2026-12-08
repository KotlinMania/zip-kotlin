// port-lint: source aes_ctr.rs
@file:OptIn(ExperimentalUnsignedTypes::class)

package io.github.kotlinmania.zip.aesctr

import io.github.kotlinmania.rustlang.core.U128
import io.github.kotlinmania.rustlang.core.cmp.min
import io.github.kotlinmania.rustlang.core.convert.AsRef
import io.github.kotlinmania.rustlang.core.fmt.Error
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.zip.BlockEncrypt
import io.github.kotlinmania.zip.GenericArray
import io.github.kotlinmania.zip.KeyInit

// A counter mode (CTR) for AES to work with the encryption used in zip files.
//
// This was implemented since the zip specification requires the mode to not use a nonce and uses a
// different byte order (little endian) than NIST (big endian).
// See [AesCtrZipKeyStream] for more information.

/**
 * Internal block size of an AES cipher.
 */
public val AES_BLOCK_SIZE: Int = 16

/**
 * AES-128.
 */
public open class Aes128 : AesKind<UByteArray, Aes128> {
    public companion object
}

/**
 * AES-192
 */
public open class Aes192 : AesKind<UByteArray, Aes192> {
    public companion object
}

/**
 * AES-256.
 */
public open class Aes256 : AesKind<UByteArray, Aes256> {
    public companion object
}

/**
 * An AES cipher kind.
 */
public interface AesKind<out Key, out Cipher>

/**
 * An AES-CTR key stream generator.
 *
 * Implements the slightly non-standard AES-CTR variant used by WinZip AES encryption.
 *
 * Typical AES-CTR implementations combine a nonce with a 64 bit counter. WinZIP AES instead uses
 * no nonce and also uses a different byte order (little endian) than NIST (big endian).
 *
 * The stream implements the `Read` trait; encryption or decryption is performed by XOR-ing the
 * bytes from the key stream with the ciphertext/plaintext.
 */
public open class AesCtrZipKeyStream<C : AesKind<Key, Cipher>, Key, Cipher>(
    /**
     * Current AES counter.
     */
    public var counter: U128,
    /**
     * AES cipher instance.
     */
    public var cipher: Cipher,
    /**
     * Stores the currently available keystream bytes.
     */
    public var buffer: UByteArray,
    /**
     * Number of bytes already used up from `buffer`.
     */
    public var pos: Int,
) {
    public open fun fmt(f: StringBuilder): Result<Unit, Error> = run { f.append("AesCtrZipKeyStream<${Any.typeName<C>()}>(counter: ${this.counter})"); Result.Ok<Unit, Error>(Unit) }

    public companion object {
        /**
         * Creates a new zip variant AES-CTR key stream.
         *
         * # Panics
         *
         * This panics if `key` doesn't have the correct size for cipher `C`.
         */
        public fun <Key, Cipher, C> new(key: List<UByte>, newCipherFn: (Any?) -> Any?): AesCtrZipKeyStream<C, Key, Cipher> where C : AesKind<Key, Cipher>, Cipher : KeyInit, Key : AsRef<List<UByte>> = AesCtrZipKeyStream(counter = U128(0x0uL, 0x1uL), cipher = C.Cipher.new(GenericArray.fromSlice(key)), buffer = UByteArray(AES_BLOCK_SIZE) { 0u.toUByte() }, pos = AES_BLOCK_SIZE)
    }
}

/**
 * Decrypt or encrypt `target`.
 */
public fun <Key, Cipher, C> AesCtrZipKeyStream<C, Key, Cipher>.cryptInPlace(target: MutableList<UByte>) where C : AesKind<Key, Cipher>, Cipher : BlockEncrypt, Key : AsRef<List<UByte>>, Cipher : KeyInit {
    var target1 = target
    while (!target1.isEmpty()) {
        if (this.pos == AES_BLOCK_SIZE) {
            // Note: AES block size is always 16 bytes, same as u128.
            this.buffer.asMut().writeU128Le(this.counter).expect("did not expect u128 le conversion to fail")
            this.cipher.encryptBlock(GenericArray.fromMutSlice(this.buffer))
            this.counter += U128(0x0uL, 0x1uL)
            this.pos = 0
        }
        val targetLen = target1.size.min(AES_BLOCK_SIZE - this.pos)
        xor(target1.subList(0, targetLen), ((this.buffer).sliceArray(this.pos until (this.pos + targetLen))).asList())
        target1 = target1.subList(targetLen, target1.size)
        this.pos += targetLen
    }
}

public class AesCtrZipKeyStreamAesCipherAdapter<C, Key, Cipher>(
    public val value: AesCtrZipKeyStream<C, Key, Cipher>,
) : AesCipher where C : AesKind<Key, Cipher>, Cipher : BlockEncrypt {
    public override fun cryptInPlace(target: MutableList<UByte>) = this.value.cryptInPlace(target)
}

public fun <C, Key, Cipher> AesCtrZipKeyStream<C, Key, Cipher>.asAesCipher(): AesCipher where C : AesKind<Key, Cipher>, Cipher : BlockEncrypt = AesCtrZipKeyStreamAesCipherAdapter<C, Key, Cipher>(this)

/**
 * This trait allows using generic AES ciphers with different key sizes.
 */
public interface AesCipher {
    public fun cryptInPlace(target: MutableList<UByte>)
}

/**
 * XORs a slice in place with another slice.
 */
internal fun xor(dest: MutableList<UByte>, src: List<UByte>) {
    check(dest.size == src.size)
    for ((lhs, rhs) in (dest.zip(src))) {
        lhs = lhs xor rhs
    }
}
