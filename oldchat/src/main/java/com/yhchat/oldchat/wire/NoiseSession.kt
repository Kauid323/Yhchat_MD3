package com.yhchat.oldchat.wire

import com.yhchat.oldchat.RpcException
import org.bouncycastle.crypto.InvalidCipherTextException
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.bouncycastle.util.encoders.Hex
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

// The API is HTTP. Never replace the responder key with an unauthenticated
// /v3/keys response at runtime. Review the pin when the server rotates keys.
private const val SERVER_KEY = "e31a2df4e006db86b706753eb2713f971f504914e50a8b89733352700770a241"
private const val KEY_ID = 1
private const val HEADER_SIZE = 26

private fun header(kind: Int, sessionId: ByteArray, counter: Long): ByteArray =
    ByteBuffer.allocate(HEADER_SIZE).put(1).put(((kind shl 6) or KEY_ID).toByte())
        .put(sessionId).putLong(counter).array()

private fun validate(frame: ByteArray, kind: Int, minSize: Int) {
    if (frame.size < minSize || frame[0].toInt() != 1 || (frame[1].toInt() and 0xc0) != kind shl 6) {
        throw RpcException("BAD_FRAME", "旧聊响应帧无效")
    }
}

private fun sha256(a: ByteArray, b: ByteArray) = MessageDigest.getInstance("SHA-256").run {
    update(a)
    digest(b)
}

private fun split(chain: ByteArray, input: ByteArray): Pair<ByteArray, ByteArray> {
    fun mac(key: ByteArray, data: ByteArray) = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        doFinal(data)
    }
    val prk = mac(chain, input)
    val first = mac(prk, byteArrayOf(1))
    return first to mac(prk, first + 2.toByte())
}

private fun crypt(encrypt: Boolean, key: ByteArray, counter: Long, aad: ByteArray, input: ByteArray): ByteArray {
    val nonce = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putInt(0).putLong(counter).array()
    val cipher = ChaCha20Poly1305()
    cipher.init(encrypt, AEADParameters(KeyParameter(key), 128, nonce, aad))
    val output = ByteArray(cipher.getOutputSize(input.size))
    try {
        val offset = cipher.processBytes(input, 0, input.size, output, 0)
        cipher.doFinal(output, offset)
    } catch (_: InvalidCipherTextException) {
        throw RpcException("INVALID_TAG", "旧聊响应校验失败")
    }
    return output
}

/** One in-memory Noise NK session per transport. Calls are serialized by the transport. */
internal class NoiseSession private constructor(
    private val id: ByteArray,
    private val outgoing: ByteArray,
    private val incoming: ByteArray,
    val expiresAt: Long
) {
    private var counter = (System.currentTimeMillis() * 1000L) shl 16

    fun seal(payload: ByteArray): ByteArray {
        val aad = header(0, id, ++counter)
        return aad + crypt(true, outgoing, counter, aad, payload)
    }

    fun open(frame: ByteArray): ByteArray {
        validate(frame, 0, HEADER_SIZE + 16)
        if (!frame.copyOfRange(2, 18).contentEquals(id)) throw RpcException("BAD_SESSION", "旧聊会话不匹配")
        val nonce = ByteBuffer.wrap(frame, 18, 8).long
        return crypt(false, incoming, nonce, frame.copyOf(HEADER_SIZE), frame.copyOfRange(HEADER_SIZE, frame.size))
    }

    companion object {
        fun connect(post: (ByteArray) -> ByteArray): NoiseSession {
            val responder = Hex.decode(SERVER_KEY)
            val ephemeral = X25519PrivateKeyParameters(SecureRandom())
            fun agree(peer: ByteArray) = ByteArray(32).also {
                ephemeral.generateSecret(X25519PublicKeyParameters(peer, 0), it, 0)
            }
            val public = ephemeral.generatePublicKey().encoded
            val chain = "Noise_NK_25519_ChaChaPoly_SHA256".toByteArray().copyOf(32)
            var hash = sha256(chain, "ocnext-v3".toByteArray())
            hash = sha256(sha256(hash, responder), public)
            val (first, sendKey) = split(chain, agree(responder))
            val hello = crypt(true, sendKey, 0, hash, """{"client":"ocnext-android"}""".toByteArray())
            val reply = post(header(1, ByteArray(16), 0) + public + hello)
            validate(reply, 2, HEADER_SIZE + 32 + 16)
            val peer = reply.copyOfRange(HEADER_SIZE, HEADER_SIZE + 32)
            hash = sha256(sha256(hash, hello), peer)
            val (second, receiveKey) = split(first, agree(peer))
            val response = crypt(false, receiveKey, 0, hash, reply.copyOfRange(HEADER_SIZE + 32, reply.size))
            val expiry = JSONObject(response.decodeToString()).optLong("expires_at", System.currentTimeMillis() + 3600000L)
            val (outgoing, incoming) = split(second, byteArrayOf())
            return NoiseSession(reply.copyOfRange(2, 18), outgoing, incoming, expiry)
        }
    }
}
