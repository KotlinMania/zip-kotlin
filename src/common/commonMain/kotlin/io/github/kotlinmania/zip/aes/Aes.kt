// port-lint: source aes.rs
@file:OptIn(ExperimentalUnsignedTypes::class)

package io.github.kotlinmania.zip.aes

import io.github.kotlinmania.rustlang.core.cmp.min
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.zip.aesctr.AesCtrZipKeyStream
import io.github.kotlinmania.zip.result.ZipError
import io.github.kotlinmania.zip.types.AesMode

// Implementation of the AES decryption for zip files.
//
// This was implemented according to the [WinZip specification](https://www.winzip.com/win/en/aesInfo.html).
// Note that using CRC with AES depends on the used encryption specification, AE-1 or AE-2.
// If the file is marked as encrypted with AE-2 the CRC field is ignored, even if it isn't set to 0.

/**
 * The length of the password verifcation value in bytes
 */
public val PWD_VERIFY_LENGTH: Int = 2

/**
 * The length of the authentication code in bytes
 */
public val AUTH_CODE_LENGTH: Int = 10

/**
 * The number of iterations used with PBKDF2
 */
public val ITERATION_COUNT: UInt = 1000u

public sealed class Cipher {
    public class Aes128 internal constructor(valueCtorArg: AesCtrZipKeyStream<io.github.kotlinmania.zip.aesctr.Aes128>) : Cipher() {
        public var value: AesCtrZipKeyStream<io.github.kotlinmania.zip.aesctr.Aes128> = valueCtorArg
            internal set

        public operator fun component1(): AesCtrZipKeyStream<io.github.kotlinmania.zip.aesctr.Aes128> = this.value

        public fun copy(value: AesCtrZipKeyStream<io.github.kotlinmania.zip.aesctr.Aes128> = this.value): Aes128 = Aes128(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Aes128) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: AesCtrZipKeyStream<io.github.kotlinmania.zip.aesctr.Aes128>,
            ): Aes128 = Aes128(
                valueCtorArg = value,
            )
        }
    }
    public class Aes192 internal constructor(valueCtorArg: AesCtrZipKeyStream<io.github.kotlinmania.zip.aesctr.Aes192>) : Cipher() {
        public var value: AesCtrZipKeyStream<io.github.kotlinmania.zip.aesctr.Aes192> = valueCtorArg
            internal set

        public operator fun component1(): AesCtrZipKeyStream<io.github.kotlinmania.zip.aesctr.Aes192> = this.value

        public fun copy(value: AesCtrZipKeyStream<io.github.kotlinmania.zip.aesctr.Aes192> = this.value): Aes192 = Aes192(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Aes192) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: AesCtrZipKeyStream<io.github.kotlinmania.zip.aesctr.Aes192>,
            ): Aes192 = Aes192(
                valueCtorArg = value,
            )
        }
    }
    public class Aes256 internal constructor(valueCtorArg: AesCtrZipKeyStream<io.github.kotlinmania.zip.aesctr.Aes256>) : Cipher() {
        public var value: AesCtrZipKeyStream<io.github.kotlinmania.zip.aesctr.Aes256> = valueCtorArg
            internal set

        public operator fun component1(): AesCtrZipKeyStream<io.github.kotlinmania.zip.aesctr.Aes256> = this.value

        public fun copy(value: AesCtrZipKeyStream<io.github.kotlinmania.zip.aesctr.Aes256> = this.value): Aes256 = Aes256(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Aes256) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: AesCtrZipKeyStream<io.github.kotlinmania.zip.aesctr.Aes256>,
            ): Aes256 = Aes256(
                valueCtorArg = value,
            )
        }
    }

    public open fun cryptInPlace(target: MutableList<UByte>) {
        when (this) {
            is Aes128 -> {
                val (cipher) = this as Aes128
                cipher.cryptInPlace(target)
            }
            is Aes192 -> {
                val (cipher1) = this as Aes192
                cipher1.cryptInPlace(target)
            }
            is Aes256 -> {
                val (cipher2) = this as Aes256
                cipher2.cryptInPlace(target)
            }
        }
    }

    public companion object {
        /**
         * Create a `Cipher` depending on the used `AesMode` and the given `key`.
         *
         * # Panics
         *
         * This panics if `key` doesn't have the correct size for the chosen aes mode.
         */
        public fun fromMode(aesMode: AesMode, key: List<UByte>): Cipher =
            when (aesMode) {
                AesMode.Aes128 -> Cipher.Aes128(AesCtrZipKeyStream.new(key))
                AesMode.Aes192 -> Cipher.Aes192(AesCtrZipKeyStream.new(key))
                AesMode.Aes256 -> Cipher.Aes256(AesCtrZipKeyStream.new(key))
            }
    }
}

// An aes encrypted file starts with a salt, whose length depends on the used aes mode
// followed by a 2 byte password verification value
// then the variable length encrypted data
// and lastly a 10 byte authentication code
public open class AesReader<R>(
    public var reader: R,
    public var aesMode: AesMode,
    public var dataLength: ULong,
) {
    /**
     * Read the AES header bytes and validate the password.
     *
     * Even if the validation succeeds, there is still a 1 in 65536 chance that an incorrect
     * password was provided.
     * It isn't possible to check the authentication code in this step. This will be done after
     * reading and decrypting the file.
     */
    public open fun validate(password: List<UByte>): Result<AesReaderValid<R>, ZipError> {
        val saltLength = this.aesMode.saltLength()
        val keyLength = this.aesMode.keyLength()
        val salt = MutableList(saltLength) { 0 }
        when (val tryResult = this.reader.readExact(salt)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<AesReaderValid<R>, ZipError>(tryResult.errValue()) }
        // next are 2 bytes used for password verification
        val pwdVerificationValue = MutableList(PWD_VERIFY_LENGTH) { 0 }
        when (val tryResult = this.reader.readExact(pwdVerificationValue)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<AesReaderValid<R>, ZipError>(tryResult.errValue()) }
        // derive a key from the password and salt
        // the length depends on the aes key length
        val derivedKeyLen = 2 * keyLength + PWD_VERIFY_LENGTH
        val derivedKey: List<UByte> = MutableList(derivedKeyLen) { 0 }.intoBoxedSlice()
        // use PBKDF2 with HMAC-Sha1 to derive the key
        when (val tryResult = pbkdf2<Hmac<Sha1>>(password, salt, ITERATION_COUNT, derivedKey).mapErr({ e -> Error.new(ErrorKind.InvalidInput, e) })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<AesReaderValid<R>, ZipError>(tryResult.errValue()) }
        val decryptKey = ((derivedKey).subList(0, keyLength))
        val hmacKey = ((derivedKey).subList(keyLength, keyLength * 2))
        val pwdVerify = ((derivedKey).subList(derivedKeyLen - 2, (derivedKey).size))
        // the last 2 bytes should equal the password verification value
        if (pwdVerificationValue != pwdVerify) {
            // wrong password
            return Result.Err<AesReaderValid<R>, ZipError>(ZipError.InvalidPassword)
        }
        val cipher = Cipher.fromMode(this.aesMode, decryptKey)
        val hmac = Hmac.newFromSlice(hmacKey).unwrap()
        return Result.Ok<AesReaderValid<R>, ZipError>(AesReaderValid(reader = this.reader, dataRemaining = this.dataLength, cipher = cipher, hmac = hmac, finalized = false))
    }

    /**
     * Read the AES header bytes and returns the verification value and salt.
     *
     * # Returns
     *
     * the verification value and the salt
     */
    public open fun getVerificationValueAndSalt(): Result<Pair<UByteArray, List<UByte>>, Error> {
        val saltLength = this.aesMode.saltLength()
        val salt = MutableList(saltLength) { 0 }
        when (val tryResult = this.reader.readExact(salt)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Pair<UByteArray, List<UByte>>, Error>(tryResult.errValue()) }
        // next are 2 bytes used for password verification
        val pwdVerificationValue = MutableList(PWD_VERIFY_LENGTH) { 0 }
        when (val tryResult = this.reader.readExact(pwdVerificationValue)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Pair<UByteArray, List<UByte>>, Error>(tryResult.errValue()) }
        return Result.Ok<Pair<UByteArray, List<UByte>>, Error>(Pair(pwdVerificationValue, salt))
    }

    public companion object {
        public fun <R> new(reader: R, aesMode: AesMode, compressedSize: ULong): AesReader<R> {
            val dataLength = compressedSize - (PWD_VERIFY_LENGTH + AUTH_CODE_LENGTH + aesMode.saltLength()).toULong()
            return AesReader(reader = reader, aesMode = aesMode, dataLength = dataLength)
        }
    }
}

/**
 * A reader for aes encrypted files, which has already passed the first password check.
 *
 * There is a 1 in 65536 chance that an invalid password passes that check.
 * After the data has been read and decrypted an HMAC will be checked and provide a final means
 * to check if either the password is invalid or if the data has been changed.
 */
public open class AesReaderValid<R : Read<R>> internal constructor(
    public var reader: R,
    public var dataRemaining: ULong,
    public var cipher: Cipher,
    hmacCtorArg: Hmac<Sha1>,
    public var finalized: Boolean,
) : Read<AesReaderValid<R>> {
    public var hmac: Hmac<Sha1> = hmacCtorArg
        internal set

    /**
     * This implementation does not fulfill all requirements set in the trait documentation.
     *
     * ```kotlin
     * "If an error is returned then it must be guaranteed that no bytes were read."
     * ```
     *
     * Whether this applies to errors that occur while reading the encrypted data depends on the
     * underlying reader. If the error occurs while verifying the HMAC, the reader might become
     * practically unusable, since its position after the error is not known.
     */
    public override fun read(buf: MutableList<UByte>): Result<Int, Error> {
        if (this.dataRemaining == 0uL) {
            return Result.Ok<Int, Error>(0)
        }
        // get the number of bytes to read, compare as u64 to make sure we can read more than
        // 2^32 bytes even on 32 bit systems.
        val bytesToRead = this.dataRemaining.min(buf.size.toULong()).toInt()
        val read = when (val tryResult = this.reader.read(buf.subList(0, bytesToRead))) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Int, Error>(tryResult.errValue()) }
        this.dataRemaining -= read.toULong()
        // Update the hmac with the encrypted data
        this.hmac.update(((buf).subList(0, read)))
        // decrypt the data
        this.cipher.cryptInPlace(buf.subList(0, read))
        // if there is no data left to read, check the integrity of the data
        if (this.dataRemaining == 0uL) {
            check(!this.finalized) { "Tried to use an already finalized HMAC. This is a bug!" }
            this.finalized = true
            // Zip uses HMAC-Sha1-80, which only uses the first half of the hash
            // see https://www.winzip.com/win/en/aesInfo.html#auth-faq
            val readAuthCode = MutableList(AUTH_CODE_LENGTH) { 0 }
            when (val tryResult = this.reader.readExact(readAuthCode)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Int, Error>(tryResult.errValue()) }
            val computedAuthCode = this.hmac.finalizeReset().intoBytes()[0 until AUTH_CODE_LENGTH]
            // use constant time comparison to mitigate timing attacks
            if (!constantTimeEq(computedAuthCode, readAuthCode)) {
                return Result.Err<Int, Error>(Error.new(ErrorKind.InvalidData, "Invalid authentication code, this could be due to an invalid password or errors in the data"))
            }
        }
        return Result.Ok<Int, Error>(read)
    }

    /**
     * Consumes this decoder, returning the underlying reader.
     */
    public open fun intoInner(): R = this.reader

    public companion object {
        public operator fun <R : Read<R>> invoke(
            reader: R,
            dataRemaining: ULong,
            cipher: Cipher,
            hmac: Hmac<Sha1>,
            finalized: Boolean,
        ): AesReaderValid<R> = AesReaderValid<R>(
            reader = reader,
            dataRemaining = dataRemaining,
            cipher = cipher,
            hmacCtorArg = hmac,
            finalized = finalized,
        )
    }
}

public open class AesWriter<W> internal constructor(
    public var writer: W,
    public var cipher: Cipher,
    hmacCtorArg: Hmac<Sha1>,
    bufferCtorArg: Zeroizing<List<UByte>>,
    public var encryptedFileHeader: List<UByte>?,
) {
    public var hmac: Hmac<Sha1> = hmacCtorArg
        internal set

    public var buffer: Zeroizing<List<UByte>> = bufferCtorArg
        internal set

    public open fun finish(): Result<W, Error> {
        when (val tryResult = this.writeEncryptedFileHeader()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<W, Error>(tryResult.errValue()) }
        // Zip uses HMAC-Sha1-80, which only uses the first half of the hash
        // see https://www.winzip.com/win/en/aesInfo.html#auth-faq
        val computedAuthCode = this.hmac.finalizeReset().intoBytes()[0 until AUTH_CODE_LENGTH]
        when (val tryResult = this.writer.writeAll(computedAuthCode)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<W, Error>(tryResult.errValue()) }
        return Result.Ok<W, Error>(this.writer)
    }

    /**
     * The AES encryption specification requires some metadata being written at the start of the
     * file data section, but this can only be done once the extra data writing has been finished
     * so we can't do it when the writer is constructed.
     */
    public open fun writeEncryptedFileHeader(): Result<Unit, Error> {
        when (val matchVal = this.encryptedFileHeader.also { this.encryptedFileHeader = null }) {
            null -> {}
            else -> {
                val header = matchVal
                when (val tryResult = this.writer.writeAll(header)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Unit, Error>(tryResult.errValue()) }
            }
        }
        return Result.Ok<Unit, Error>(Unit)
    }

    public companion object {
        public operator fun <W> invoke(
            writer: W,
            cipher: Cipher,
            hmac: Hmac<Sha1>,
            buffer: Zeroizing<List<UByte>>,
            encryptedFileHeader: List<UByte>?,
        ): AesWriter<W> = AesWriter<W>(
            writer = writer,
            cipher = cipher,
            hmacCtorArg = hmac,
            bufferCtorArg = buffer,
            encryptedFileHeader = encryptedFileHeader,
        )

        public fun <W> new(writer: W, aesMode: AesMode, password: List<UByte>): Result<AesWriter<W>, Error> {
            val saltLength = aesMode.saltLength()
            val keyLength = aesMode.keyLength()
            var encryptedFileHeader = ArrayList(saltLength + 2)
            val salt = MutableList(saltLength) { 0 }
            when (val tryResult = fill(salt)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<AesWriter<W>, Error>(tryResult.errValue()) }
            when (val tryResult = encryptedFileHeader.writeAll(salt)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<AesWriter<W>, Error>(tryResult.errValue()) }
            // Derive a key from the password and salt.  The length depends on the aes key length
            val derivedKeyLen = 2 * keyLength + PWD_VERIFY_LENGTH
            val derivedKey: Zeroizing<List<UByte>> = Zeroizing.new(MutableList(derivedKeyLen) { 0 })
            // Use PBKDF2 with HMAC-Sha1 to derive the key.
            when (val tryResult = pbkdf2<Hmac<Sha1>>(password, salt, ITERATION_COUNT, derivedKey).mapErr({ e -> Error.new(ErrorKind.InvalidInput, e) })) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<AesWriter<W>, Error>(tryResult.errValue()) }
            val encryptionKey = derivedKey[0 until keyLength]
            val hmacKey = derivedKey[keyLength until keyLength * 2]
            val pwdVerify = derivedKey[derivedKeyLen - 2 until derivedKey.size].toMutableList()
            when (val tryResult = encryptedFileHeader.writeAll(pwdVerify)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<AesWriter<W>, Error>(tryResult.errValue()) }
            val cipher = Cipher.fromMode(aesMode, encryptionKey)
            val hmac = Hmac.newFromSlice(hmacKey).unwrap()
            return Result.Ok<AesWriter<W>, Error>(AesWriter(writer = writer, cipher = cipher, hmac = hmac, buffer = Default.default(), encryptedFileHeader = encryptedFileHeader))
        }
    }
}

public fun <W : Write<W>> AesWriter<W>.write(buf: List<UByte>): Result<Int, Error> {
    when (val tryResult = this.writeEncryptedFileHeader()) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Int, Error>(tryResult.errValue()) }
    // Fill the internal buffer and encrypt it in-place.
    this.buffer.extendFromSlice(buf)
    this.cipher.cryptInPlace(this.buffer)
    // Update the hmac with the encrypted data.
    this.hmac.update(this.buffer)
    // Write the encrypted buffer to the inner writer.  We need to use `writeAll` here as if
    // we only write parts of the data we can't easily reverse the keystream in the cipher
    // implementation.
    when (val tryResult = this.writer.writeAll(this.buffer)) { is Result.Ok<*, *> -> tryResult.okValue(); is Result.Err<*, *> -> return Result.Err<Int, Error>(tryResult.errValue()) }
    // Zeroize the backing memory before clearing the buffer to prevent cleartext data from
    // being left in memory.
    this.buffer.zeroize()
    this.buffer.clear()
    return Result.Ok<Int, Error>(buf.size)
}

public fun <W : Write<W>> AesWriter<W>.flush(): Result<Unit, Error> = this.writer.flush()
