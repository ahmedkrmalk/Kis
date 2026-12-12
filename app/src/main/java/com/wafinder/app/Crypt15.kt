package com.wafinder.app

import android.database.sqlite.SQLiteDatabase
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class WrongKeyException : Exception()

object Crypt15 {
    fun hexToBytes(s: String): ByteArray =
        ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray {
        val m = Mac.getInstance("HmacSHA256")
        m.init(SecretKeySpec(key, "HmacSHA256"))
        return m.doFinal(data)
    }

    private fun deriveKey(root: ByteArray): ByteArray {
        val prk = hmac(ByteArray(32), root)
        return hmac(prk, "backup encryption".toByteArray() + byteArrayOf(1))
    }

    private fun readVarint(b: ByteArray, p: IntArray): Long {
        var r = 0L; var s = 0
        while (true) {
            val x = b[p[0]++].toInt() and 0xff
            r = r or ((x and 0x7f).toLong() shl s)
            if (x and 0x80 == 0) return r
            s += 7
        }
    }

    private fun fields(b: ByteArray): List<Pair<Int, ByteArray>> {
        val res = ArrayList<Pair<Int, ByteArray>>()
        val p = intArrayOf(0)
        try {
            while (p[0] < b.size) {
                val tag = readVarint(b, p)
                val f = (tag shr 3).toInt()
                when ((tag and 7).toInt()) {
                    0 -> readVarint(b, p)
                    1 -> p[0] += 8
                    5 -> p[0] += 4
                    2 -> {
                        val len = readVarint(b, p).toInt()
                        res.add(f to b.copyOfRange(p[0], p[0] + len)); p[0] += len
                    }
                    else -> return res
                }
            }
        } catch (_: Exception) {}
        return res
    }

    private fun findIv(header: ByteArray): ByteArray? {
        val top = fields(header)
        for ((f, v) in top) if (f == 3) fields(v).firstOrNull { it.first == 1 && it.second.size == 16 }?.let { return it.second }
        for ((_, v) in top) fields(v).firstOrNull { it.second.size == 16 }?.let { return it.second }
        return null
    }

    fun decryptToSqlite(data: ByteArray, rootKeyHex: String, outFile: File) {
        val key = SecretKeySpec(deriveKey(hexToBytes(rootKeyHex)), "AES")
        val hSize = data[0].toInt() and 0xff
        var lastError: Exception = IllegalStateException("صيغة الملف غير مدعومة (يدعم crypt15 فقط)")
        var bad = false
        for (start in intArrayOf(2, 1)) {
            try {
                val header = data.copyOfRange(start, start + hSize)
                val iv = findIv(header) ?: continue
                val body = data.copyOfRange(start + hSize, data.size - 16)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                val plain = cipher.doFinal(body)
                val inf = Inflater()
                inf.setInput(plain)
                val bos = ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                while (!inf.finished()) {
                    val n = inf.inflate(buf)
                    if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
                    bos.write(buf, 0, n)
                }
                outFile.writeBytes(bos.toByteArray())
                return
            } catch (e: javax.crypto.AEADBadTagException) { bad = true } catch (e: Exception) { lastError = e }
        }
        if (bad) throw WrongKeyException()
        throw lastError
    }

    fun readMessages(db: File): List<Msg> {
        val out = ArrayList<Msg>()
        val d = SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READONLY)
        d.use {
            val queries = listOf(
                "SELECT m.timestamp, m.from_me, m.text_data, j.raw_string FROM message m " +
                    "LEFT JOIN chat c ON c._id = m.chat_row_id LEFT JOIN jid j ON j._id = c.jid_row_id " +
                    "WHERE m.text_data IS NOT NULL AND m.text_data != '' ORDER BY m.timestamp DESC LIMIT 20000",
                "SELECT timestamp, key_from_me, data, key_remote_jid FROM messages " +
                    "WHERE data IS NOT NULL AND data != '' ORDER BY timestamp DESC LIMIT 20000"
            )
            for (q in queries) {
                try {
                    it.rawQuery(q, null).use { c ->
                        while (c.moveToNext()) out.add(Msg(c.getString(3) ?: "?", c.getInt(1) == 1, c.getLong(0), c.getString(2)))
                    }
                    if (out.isNotEmpty()) break
                } catch (_: Exception) {}
            }
        }
        return out
    }
}
