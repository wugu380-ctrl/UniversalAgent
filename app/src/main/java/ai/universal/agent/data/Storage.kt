package ai.universal.agent.data

import ai.universal.agent.Profile
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypt the complete connection profile, including headers and custom parameters. */
class ProfileVault(context: Context) {
    private val prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE)
    private val alias = "ua.profiles.v1"
    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        check(create)
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        return gen.generateKey()
    }

    fun read(): List<Profile> {
        val data = prefs.getString("encrypted", null) ?: return emptyList()
        val bytes = Base64.decode(data, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes, 0, 12))
        val json = JSONArray(String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8))
        return List(json.length()) { decodeProfile(json.getJSONObject(it)) }
    }

    fun write(profiles: List<Profile>) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        check(cipher.iv.size == 12)
        val json = JSONArray().also { arr -> profiles.forEach { arr.put(it.encode()) } }
        val bytes = cipher.iv + cipher.doFinal(json.toString().toByteArray())
        check(prefs.edit().putString("encrypted", Base64.encodeToString(bytes, Base64.NO_WRAP)).commit())
    }

    fun reset() { check(prefs.edit().clear().commit()) }
}

/** Stable row order and per-message writes keep streamed output independent from other chats. */
class History(context: Context) : SQLiteOpenHelper(context, "history.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE messages (chat TEXT NOT NULL, idx INTEGER NOT NULL, body TEXT NOT NULL, PRIMARY KEY(chat,idx))")
    }
    override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) = error("需要数据库迁移")

    fun load(): List<Chat> {
        val grouped = linkedMapOf<String, MutableList<Entry>>()
        readableDatabase.rawQuery("SELECT chat,body FROM messages ORDER BY chat,idx", null).use {
            while (it.moveToNext()) {
                grouped.getOrPut(it.getString(0)) { mutableListOf() }
                    .add(Entry.decode(JSONObject(it.getString(1))))
            }
        }
        return grouped.map { (id, entries) ->
            val chat = Chat(id, entries)
            if (entries.last().phase == Phase.RUNNING) {
                chat.recover().also { save(it, entries.lastIndex) }
            } else chat
        }.sortedByDescending { it.entries.last().time }
    }

    fun save(chat: Chat, from: Int) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (i in from until chat.entries.size) {
                db.replaceOrThrow("messages", null, ContentValues().apply {
                    put("chat", chat.id); put("idx", i)
                    put("body", chat.entries[i].encode().toString())
                })
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun delete(id: String) = writableDatabase.delete("messages", "chat=?", arrayOf(id))
}
