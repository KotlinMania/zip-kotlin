// port-lint: source zipcrypto.rs
@file:OptIn(ExperimentalUnsignedTypes::class)

package io.github.kotlinmania.zip.zipcrypto

import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.io.read.Read
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.fmt.Error
import io.github.kotlinmania.rustlang.core.io.write.Write
import io.github.kotlinmania.rustlang.core.num.wrapping.Wrapping
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.zip.result.ZipError

// Implementation of the ZipCrypto algorithm
//
// The following paper was used to implement the ZipCrypto algorithm:
// [https://courses.cs.ut.ee/MTAT.07.022/2015_fall/uploads/Main/dmitri-report-f15-16.pdf](https://courses.cs.ut.ee/MTAT.07.022/2015_fall/uploads/Main/dmitri-report-f15-16.pdf)

/**
 * A container to hold the current key state
 */
public open class ZipCryptoKeys internal constructor(
    key0CtorArg: Wrapping<UInt>,
    key1CtorArg: Wrapping<UInt>,
    key2CtorArg: Wrapping<UInt>,
) {
    public var key0: Wrapping<UInt> = key0CtorArg
        internal set

    public var key1: Wrapping<UInt> = key1CtorArg
        internal set

    public var key2: Wrapping<UInt> = key2CtorArg
        internal set

    public open fun clone(): ZipCryptoKeys = ZipCryptoKeys(key0, key1, key2)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ZipCryptoKeys) return false
        if (this.key0 != other.key0) return false
        if (this.key1 != other.key1) return false
        if (this.key2 != other.key2) return false
        return true
    }

    override fun hashCode(): Int {
        var result = this.key0.hashCode()
        result = 31 * result + this.key1.hashCode()
        result = 31 * result + this.key2.hashCode()
        return result
    }

    public open fun fmt(f: StringBuilder): Result<Unit, Error> = run { f.append("ZipCryptoKeys::of(${this.key0},${this.key1},${this.key2})"); Result.Ok<Unit, Error>(Unit) }

    public open fun update(input: UByte) {
        this.key0 = ZipCryptoKeys.crc32(this.key0, input)
        this.key1 = (this.key1 + (this.key0 and Wrapping(0xff))) * Wrapping(0x08088405) + Wrapping(1)
        this.key2 = ZipCryptoKeys.crc32(this.key2, ((this.key1 shr 24).first).toUByte())
    }

    public open fun streamByte(): UByte {
        val temp: Wrapping<UShort> = Wrapping(this.key2.value.toUShort()) or Wrapping(3)
        return (((temp * (temp xor Wrapping(1))) shr 8).first).toUByte()
    }

    public open fun decryptByte(cipherByte: UByte): UByte {
        val plainByte: UByte = this.streamByte() xor cipherByte
        this.update(plainByte)
        return plainByte
    }

    public open fun encryptByte(plainByte: UByte): UByte {
        val cipherByte: UByte = this.streamByte() xor plainByte
        this.update(plainByte)
        return cipherByte
    }

    public companion object {
        public operator fun invoke(
            key0: Wrapping<UInt>,
            key1: Wrapping<UInt>,
            key2: Wrapping<UInt>,
        ): ZipCryptoKeys = ZipCryptoKeys(
            key0CtorArg = key0,
            key1CtorArg = key1,
            key2CtorArg = key2,
        )

        public fun new(): ZipCryptoKeys = ZipCryptoKeys(key0 = Wrapping(0x12345678), key1 = Wrapping(0x23456789), key2 = Wrapping(0x34567890))

        public fun of(key0: UInt, key1: UInt, key2: UInt): ZipCryptoKeys = ZipCryptoKeys(key0 = Wrapping(key0), key1 = Wrapping(key1), key2 = Wrapping(key2))

        public fun crc32(crc: Wrapping<UInt>, input: UByte): Wrapping<UInt> = (crc shr 8) xor Wrapping(CRCTABLE[(((crc and Wrapping(0xff)).first).toUByte() xor input).toInt()])

        public fun derive(password: List<UByte>): ZipCryptoKeys {
            val keys = ZipCryptoKeys.new()
            for (byte in password) {
                keys.update(byte)
            }
            return keys
        }
    }
}

/**
 * A ZipCrypto reader with unverified password
 */
public open class ZipCryptoReader<R>(
    public var file: R,
    public var keys: ZipCryptoKeys,
) {
    public companion object {
        /**
         * Note: The password is `[UByte]` and not `String` because the
         * [zip specification](https://pkware.cachefly.net/webdocs/APPNOTE/APPNOTE-6.3.3.TXT)
         * does not specify password encoding (see function `updateKeys` in the specification).
         * Therefore, if `String` was used, the password would be UTF-8 and it
         * would be impossible to decrypt files that were encrypted with a
         * password byte sequence that is unrepresentable in UTF-8.
         */
        public fun <R : Read<R>> new(file: R, password: List<UByte>): ZipCryptoReader<R> = ZipCryptoReader(file = file, keys = ZipCryptoKeys.derive(password))
    }
}

public sealed class ZipCryptoValidator {
    public data class PkzipCrc32(public var value: UInt) : ZipCryptoValidator()
    public data class InfoZipMsdosTime(public var value: UShort) : ZipCryptoValidator()
}

/**
 * Read the ZipCrypto header bytes and validate the password.
 */
public fun <R : Read<R>> ZipCryptoReader<R>.validate(validator: ZipCryptoValidator): Result<ZipCryptoReaderValid<R>, ZipError> {
    // ZipCrypto prefixes a file with a 12 byte header
    val headerBuf = UByteArray(12) { 0u.toUByte() }
    when (val tryResult = this.file.readExact(headerBuf.toMutableList())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<ZipCryptoReaderValid<R>, ZipError>(tryResult.errValue()) }
    for (idx in headerBuf.indices) {
        headerBuf[idx] = this.keys.decryptByte(headerBuf[idx])
    }
    when (validator) {
        is ZipCryptoValidator.PkzipCrc32 -> {
            val (crc32Plaintext) = validator
            // PKZIP before 2.0 used 2 byte CRC check.
            // PKZIP 2.0+ used 1 byte CRC check. It's more secure.
            // We also use 1 byte CRC.
            if ((crc32Plaintext shr 24).toUByte() != headerBuf[11]) {
                return Result.Err<ZipCryptoReaderValid<R>, ZipError>(ZipError.InvalidPassword)
            }
        }
        is ZipCryptoValidator.InfoZipMsdosTime -> {
            val (lastModTime) = validator
            // Info-ZIP modification to ZipCrypto format:
            // If bit 3 of the general purpose bit flag is set
            // (indicates that the file uses a data-descriptor section),
            // it uses high byte of 16-bit File Time.
            // Info-ZIP code probably writes 2 bytes of File Time.
            // We check only 1 byte.
            if (((lastModTime.toUInt() shr 8).toUShort()).toUByte() != headerBuf[11]) {
                return Result.Err<ZipCryptoReaderValid<R>, ZipError>(ZipError.InvalidPassword)
            }
        }
    }
    return Result.Ok<ZipCryptoReaderValid<R>, ZipError>(ZipCryptoReaderValid(reader = this))
}

public open class ZipCryptoWriter<W> internal constructor(
    public var writer: W,
    bufferCtorArg: Vec<UByte, Global>,
    public var keys: ZipCryptoKeys,
) {
    public var buffer: Vec<UByte, Global> = bufferCtorArg
        internal set

    public companion object {
        public operator fun <W> invoke(
            writer: W,
            buffer: Vec<UByte, Global>,
            keys: ZipCryptoKeys,
        ): ZipCryptoWriter<W> = ZipCryptoWriter<W>(
            writer = writer,
            bufferCtorArg = buffer,
            keys = keys,
        )
    }
}

public fun <W : Write<W>> ZipCryptoWriter<W>.finish(crc32: UInt): Result<W, io.github.kotlinmania.rustlang.core.io.error.Error> {
    this.buffer.set(11, (crc32 shr 24).toUByte())
    for (idx in this.buffer.indices) {
        this.buffer[idx] = this.keys.encryptByte(this.buffer[idx])
    }
    when (val tryResult = this.writer.writeAll(this.buffer)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<W, io.github.kotlinmania.rustlang.core.io.error.Error>(tryResult.errValue()) }
    when (val tryResult = this.writer.flush()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<W, io.github.kotlinmania.rustlang.core.io.error.Error>(tryResult.errValue()) }
    return Result.Ok<W, io.github.kotlinmania.rustlang.core.io.error.Error>(this.writer)
}

public fun <W : Write<W>> ZipCryptoWriter<W>.write(buf: List<UByte>): Result<Int, io.github.kotlinmania.rustlang.core.io.error.Error> {
    this.buffer.extendFromSlice(buf)
    return Result.Ok<Int, io.github.kotlinmania.rustlang.core.io.error.Error>(buf.size)
}

public fun <W : Write<W>> ZipCryptoWriter<W>.flush(): Result<Unit, io.github.kotlinmania.rustlang.core.io.error.Error> = Result.Ok<Unit, io.github.kotlinmania.rustlang.core.io.error.Error>(Unit)

/**
 * A ZipCrypto reader with verified password
 */
public open class ZipCryptoReaderValid<R>(
    public var reader: ZipCryptoReader<R>,
) {
    public companion object
}

public fun <R : Read<R>> ZipCryptoReaderValid<R>.read(buf: MutableList<UByte>): Result<Int, io.github.kotlinmania.rustlang.core.io.error.Error> {
    // Note: There might be potential for optimization. Inspiration can be found at:
    // https://github.com/kornelski/7z/blob/master/CPP/7zip/Crypto/ZipCrypto.cpp
    val n = when (val tryResult = this.reader.file.read(buf)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Int, io.github.kotlinmania.rustlang.core.io.error.Error>(tryResult.errValue()) }
    for (idx in ArrayDeque(buf).take(n).indices) {
        ArrayDeque(buf).take(n)[idx] = this.reader.keys.decryptByte(ArrayDeque(buf).take(n)[idx])
    }
    return Result.Ok<Int, io.github.kotlinmania.rustlang.core.io.error.Error>(n)
}

/**
 * Consumes this decoder, returning the underlying reader.
 */
public fun <R : Read<R>> ZipCryptoReaderValid<R>.intoInner(): R = this.reader.file

public val CRCTABLE: UIntArray = uintArrayOf(0x00000000u, 0x77073096u, 0xee0e612cu, 0x990951bau, 0x076dc419u, 0x706af48fu, 0xe963a535u, 0x9e6495a3u, 0x0edb8832u, 0x79dcb8a4u, 0xe0d5e91eu, 0x97d2d988u, 0x09b64c2bu, 0x7eb17cbdu, 0xe7b82d07u, 0x90bf1d91u, 0x1db71064u, 0x6ab020f2u, 0xf3b97148u, 0x84be41deu, 0x1adad47du, 0x6ddde4ebu, 0xf4d4b551u, 0x83d385c7u, 0x136c9856u, 0x646ba8c0u, 0xfd62f97au, 0x8a65c9ecu, 0x14015c4fu, 0x63066cd9u, 0xfa0f3d63u, 0x8d080df5u, 0x3b6e20c8u, 0x4c69105eu, 0xd56041e4u, 0xa2677172u, 0x3c03e4d1u, 0x4b04d447u, 0xd20d85fdu, 0xa50ab56bu, 0x35b5a8fau, 0x42b2986cu, 0xdbbbc9d6u, 0xacbcf940u, 0x32d86ce3u, 0x45df5c75u, 0xdcd60dcfu, 0xabd13d59u, 0x26d930acu, 0x51de003au, 0xc8d75180u, 0xbfd06116u, 0x21b4f4b5u, 0x56b3c423u, 0xcfba9599u, 0xb8bda50fu, 0x2802b89eu, 0x5f058808u, 0xc60cd9b2u, 0xb10be924u, 0x2f6f7c87u, 0x58684c11u, 0xc1611dabu, 0xb6662d3du, 0x76dc4190u, 0x01db7106u, 0x98d220bcu, 0xefd5102au, 0x71b18589u, 0x06b6b51fu, 0x9fbfe4a5u, 0xe8b8d433u, 0x7807c9a2u, 0x0f00f934u, 0x9609a88eu, 0xe10e9818u, 0x7f6a0dbbu, 0x086d3d2du, 0x91646c97u, 0xe6635c01u, 0x6b6b51f4u, 0x1c6c6162u, 0x856530d8u, 0xf262004eu, 0x6c0695edu, 0x1b01a57bu, 0x8208f4c1u, 0xf50fc457u, 0x65b0d9c6u, 0x12b7e950u, 0x8bbeb8eau, 0xfcb9887cu, 0x62dd1ddfu, 0x15da2d49u, 0x8cd37cf3u, 0xfbd44c65u, 0x4db26158u, 0x3ab551ceu, 0xa3bc0074u, 0xd4bb30e2u, 0x4adfa541u, 0x3dd895d7u, 0xa4d1c46du, 0xd3d6f4fbu, 0x4369e96au, 0x346ed9fcu, 0xad678846u, 0xda60b8d0u, 0x44042d73u, 0x33031de5u, 0xaa0a4c5fu, 0xdd0d7cc9u, 0x5005713cu, 0x270241aau, 0xbe0b1010u, 0xc90c2086u, 0x5768b525u, 0x206f85b3u, 0xb966d409u, 0xce61e49fu, 0x5edef90eu, 0x29d9c998u, 0xb0d09822u, 0xc7d7a8b4u, 0x59b33d17u, 0x2eb40d81u, 0xb7bd5c3bu, 0xc0ba6cadu, 0xedb88320u, 0x9abfb3b6u, 0x03b6e20cu, 0x74b1d29au, 0xead54739u, 0x9dd277afu, 0x04db2615u, 0x73dc1683u, 0xe3630b12u, 0x94643b84u, 0x0d6d6a3eu, 0x7a6a5aa8u, 0xe40ecf0bu, 0x9309ff9du, 0x0a00ae27u, 0x7d079eb1u, 0xf00f9344u, 0x8708a3d2u, 0x1e01f268u, 0x6906c2feu, 0xf762575du, 0x806567cbu, 0x196c3671u, 0x6e6b06e7u, 0xfed41b76u, 0x89d32be0u, 0x10da7a5au, 0x67dd4accu, 0xf9b9df6fu, 0x8ebeeff9u, 0x17b7be43u, 0x60b08ed5u, 0xd6d6a3e8u, 0xa1d1937eu, 0x38d8c2c4u, 0x4fdff252u, 0xd1bb67f1u, 0xa6bc5767u, 0x3fb506ddu, 0x48b2364bu, 0xd80d2bdau, 0xaf0a1b4cu, 0x36034af6u, 0x41047a60u, 0xdf60efc3u, 0xa867df55u, 0x316e8eefu, 0x4669be79u, 0xcb61b38cu, 0xbc66831au, 0x256fd2a0u, 0x5268e236u, 0xcc0c7795u, 0xbb0b4703u, 0x220216b9u, 0x5505262fu, 0xc5ba3bbeu, 0xb2bd0b28u, 0x2bb45a92u, 0x5cb36a04u, 0xc2d7ffa7u, 0xb5d0cf31u, 0x2cd99e8bu, 0x5bdeae1du, 0x9b64c2b0u, 0xec63f226u, 0x756aa39cu, 0x026d930au, 0x9c0906a9u, 0xeb0e363fu, 0x72076785u, 0x05005713u, 0x95bf4a82u, 0xe2b87a14u, 0x7bb12baeu, 0x0cb61b38u, 0x92d28e9bu, 0xe5d5be0du, 0x7cdcefb7u, 0x0bdbdf21u, 0x86d3d2d4u, 0xf1d4e242u, 0x68ddb3f8u, 0x1fda836eu, 0x81be16cdu, 0xf6b9265bu, 0x6fb077e1u, 0x18b74777u, 0x88085ae6u, 0xff0f6a70u, 0x66063bcau, 0x11010b5cu, 0x8f659effu, 0xf862ae69u, 0x616bffd3u, 0x166ccf45u, 0xa00ae278u, 0xd70dd2eeu, 0x4e048354u, 0x3903b3c2u, 0xa7672661u, 0xd06016f7u, 0x4969474du, 0x3e6e77dbu, 0xaed16a4au, 0xd9d65adcu, 0x40df0b66u, 0x37d83bf0u, 0xa9bcae53u, 0xdebb9ec5u, 0x47b2cf7fu, 0x30b5ffe9u, 0xbdbdf21cu, 0xcabac28au, 0x53b39330u, 0x24b4a3a6u, 0xbad03605u, 0xcdd70693u, 0x54de5729u, 0x23d967bfu, 0xb3667a2eu, 0xc4614ab8u, 0x5d681b02u, 0x2a6f2b94u, 0xb40bbe37u, 0xc30c8ea1u, 0x5a05df1bu, 0x2d02ef8du)
