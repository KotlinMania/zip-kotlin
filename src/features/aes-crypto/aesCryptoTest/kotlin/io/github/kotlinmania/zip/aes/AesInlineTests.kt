// port-lint: tests aes.rs
package io.github.kotlinmania.zip.aes

import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.new
import io.github.kotlinmania.rustlang.core.io.cursor.Cursor
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.zip.crc32.readToEnd
import io.github.kotlinmania.zip.result.ZipError
import io.github.kotlinmania.zip.types.AesMode

// Implementation of the AES decryption for zip files.
//
// This was implemented according to the [WinZip specification](https://www.winzip.com/win/en/aesInfo.html).
// Note that using CRC with AES depends on the used encryption specification, AE-1 or AE-2.
// If the file is marked as encrypted with AE-2 the CRC field is ignored, even if it isn't set to 0.

/**
 * Checks whether `AesReader` can successfully decrypt what `AesWriter` produces.
 */
internal fun roundtrip(aesMode: AesMode, password: List<UByte>, plaintext: List<UByte>): Result<Boolean, ZipError> {
    val buf = Cursor.new(Vec.new())
    val readBuffer = Vec.new()
    run {
        val writer = when (val tryResult = AesWriter.new(buf, aesMode, password)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Boolean, ZipError>(tryResult.errValue()) }
        when (val tryResult = writer.writeAll(plaintext)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Boolean, ZipError>(tryResult.errValue()) }
        when (val tryResult = writer.finish()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Boolean, ZipError>(tryResult.errValue()) }
    }
    // Reset cursor position to the beginning.
    buf.setPosition(0)
    run {
        val compressedLength = buf.getRef().len().toULong()
        val reader = when (val tryResult = AesReader.new(buf, aesMode, compressedLength).validate(password)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Boolean, ZipError>(tryResult.errValue()) }
        when (val tryResult = reader.readToEnd(readBuffer)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Boolean, ZipError>(tryResult.errValue()) }
    }
    return Result.Ok<Boolean, ZipError>(plaintext == readBuffer)
}

public class AesInlineTests {
    @kotlin.test.Test
    public fun cryptAes2560Byte() {
        val plaintext = listOf()
        val password = "some super secret password".encodeToByteArray()
        check(roundtrip(AesMode.Aes256, password, plaintext).expect("could encrypt and decrypt"))
    }

    @kotlin.test.Test
    public fun cryptAes1285Byte() {
        val plaintext = "asdf\n".encodeToByteArray()
        val password = "some super secret password".encodeToByteArray()
        check(roundtrip(AesMode.Aes128, password, plaintext).expect("could encrypt and decrypt"))
    }

    @kotlin.test.Test
    public fun cryptAes1925Byte() {
        val plaintext = "asdf\n".encodeToByteArray()
        val password = "some super secret password".encodeToByteArray()
        check(roundtrip(AesMode.Aes192, password, plaintext).expect("could encrypt and decrypt"))
    }

    @kotlin.test.Test
    public fun cryptAes2565Byte() {
        val plaintext = "asdf\n".encodeToByteArray()
        val password = "some super secret password".encodeToByteArray()
        check(roundtrip(AesMode.Aes256, password, plaintext).expect("could encrypt and decrypt"))
    }

    @kotlin.test.Test
    public fun cryptAes12840Byte() {
        val plaintext = "Lorem ipsum dolor sit amet, consectetur\n".encodeToByteArray()
        val password = "some super secret password".encodeToByteArray()
        check(roundtrip(AesMode.Aes128, password, plaintext).expect("could encrypt and decrypt"))
    }

    @kotlin.test.Test
    public fun cryptAes19240Byte() {
        val plaintext = "Lorem ipsum dolor sit amet, consectetur\n".encodeToByteArray()
        val password = "some super secret password".encodeToByteArray()
        check(roundtrip(AesMode.Aes192, password, plaintext).expect("could encrypt and decrypt"))
    }

    @kotlin.test.Test
    public fun cryptAes25640Byte() {
        val plaintext = "Lorem ipsum dolor sit amet, consectetur\n".encodeToByteArray()
        val password = "some super secret password".encodeToByteArray()
        check(roundtrip(AesMode.Aes256, password, plaintext).expect("could encrypt and decrypt"))
    }
}
