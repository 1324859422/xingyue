package com.xingyuel.cockpit.music

import android.util.Base64
import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 网易云音乐 weapi / eapi 加解密实现（严格对齐 Binaryify/NeteaseCloudMusicApi）
 */
object NeteaseCrypto {
    private const val WEAPI_PRESET_KEY = "0CoJUm6Qyw8W8jud"
    private const val WEAPI_IV = "0102030405060708"
    private const val WEAPI_PUB_KEY_MODULUS =
        "00e0b509f6259df8642dbc35662901477df22677ec152b5ff68ace615bb7b725152b3ab17a876aea8a5aa76d2e417629ec4ee341f56135fccf695280104e0312ecbda92557c93870114af6c9d05c4f7f0c3685b7a46bee255932575cce10b424d813cfe4875d3e82047b97ddef52741d546b8e289dc6935b3ece0462db0a22b8e7"
    private const val WEAPI_PUB_KEY_EXP = "010001"
    private const val EAPI_KEY = "e82ckenh8dichen8"
    private const val BASE62 = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    private val random = SecureRandom()

    data class WeapiPayload(val params: String, val encSecKey: String)

    fun encryptWeapi(json: String): WeapiPayload {
        val secretKey = createSecretKey(16)
        val firstPass = aesCbcBase64(json, WEAPI_PRESET_KEY)
        val params = aesCbcBase64(firstPass, secretKey)
        val encSecKey = rsaEncryptNoPadding(secretKey.reversed(), WEAPI_PUB_KEY_EXP, WEAPI_PUB_KEY_MODULUS)
        return WeapiPayload(params = params, encSecKey = encSecKey)
    }

    fun encryptEapi(url: String, json: String): String {
        val message = "nobody${url}use${json}md5forencrypt"
        val digest = md5Hex(message)
        val data = "${url}-36cd479b6b5-${json}-36cd479b6b5-${digest}"
        return aesEcbHexUpper(data, EAPI_KEY)
    }

    private fun createSecretKey(length: Int): String {
        val sb = StringBuilder(length)
        repeat(length) {
            sb.append(BASE62[random.nextInt(BASE62.length)])
        }
        return sb.toString()
    }

    private fun aesCbcBase64(plainText: String, key: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        val keySpec = SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES")
        val ivSpec = IvParameterSpec(WEAPI_IV.toByteArray(Charsets.UTF_8))
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, ivSpec)
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    private fun aesEcbHexUpper(plainText: String, key: String): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        val keySpec = SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec)
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return encrypted.joinToString("") { "%02X".format(it) }
    }

    private fun rsaEncryptNoPadding(text: String, pubExpHex: String, modulusHex: String): String {
        val input = BigInteger(1, text.toByteArray(Charsets.UTF_8))
        val exp = BigInteger(pubExpHex, 16)
        val mod = BigInteger(modulusHex, 16)
        val encrypted = input.modPow(exp, mod)
        return encrypted.toString(16).padStart(256, '0')
    }

    private fun md5Hex(text: String): String {
        val md = MessageDigest.getInstance("MD5")
        val bytes = md.digest(text.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
