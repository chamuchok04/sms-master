package `in`.acmpro.smsmaster.work

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Telephony
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import `in`.acmpro.smsmaster.core.Bucket
import `in`.acmpro.smsmaster.data.Db
import `in`.acmpro.smsmaster.data.Prefs
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.security.KeyStore
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongPassphrase : Exception("Wrong passphrase")
class NeedPassphrase : Exception("This file is locked with a passphrase")
class UnknownFormat : Exception("This file isn't a backup SMS Master can read")

/** AES-256-GCM file lock. Key from the passphrase with PBKDF2-HMAC-SHA256. */
object Crypto {
    val MAGIC = "SMSMENC1".toByteArray(Charsets.US_ASCII)
    private const val ITER = 210_000

    fun derive(pass: CharArray, salt: ByteArray): SecretKey {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val bytes = f.generateSecret(PBEKeySpec(pass, salt, ITER, 256)).encoded
        return SecretKeySpec(bytes, "AES")
    }

    fun encrypting(out: OutputStream, pass: CharArray): OutputStream {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also { rnd.nextBytes(it) }
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        out.write(MAGIC); out.write(salt); out.write(iv)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, derive(pass, salt), GCMParameterSpec(128, iv))
        return CipherOutputStream(out, c)
    }

    /** Reads the whole encrypted body and checks the tag before anything is used. */
    fun decrypt(input: InputStream, pass: CharArray): ByteArray {
        val salt = ByteArray(16); val iv = ByteArray(12)
        readFully(input, salt); readFully(input, iv)
        val body = input.readBytes()
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, derive(pass, salt), GCMParameterSpec(128, iv))
        return try { c.doFinal(body) } catch (e: javax.crypto.AEADBadTagException) { throw WrongPassphrase() }
    }

    private fun readFully(i: InputStream, b: ByteArray) { var o = 0; while (o < b.size) { val n = i.read(b, o, b.size - o); if (n < 0) throw UnknownFormat(); o += n } }

    // Passphrase for automatic backups, wrapped by a key that never leaves the Android Keystore.
    private const val ALIAS = "smsm_passphrase"

    private fun ksKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        return g.generateKey()
    }

    fun wrap(pass: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, ksKey())
        val ct = c.doFinal(pass.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(c.iv + ct, Base64.NO_WRAP)
    }

    fun unwrap(s: String?): CharArray? = try {
        if (s.isNullOrEmpty()) null else {
            val all = Base64.decode(s, Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, ksKey(), GCMParameterSpec(128, all.copyOfRange(0, 12)))
            String(c.doFinal(all.copyOfRange(12, all.size)), Charsets.UTF_8).toCharArray()
        }
    } catch (e: Exception) { null }
}

data class BackupResult(val name: String, val uri: Uri, val count: Int, val size: Long)
data class ImportResult(val added: Int, val skipped: Int, val mmsSkipped: Int, val kind: String)

object Backup {
    const val MIME = "application/octet-stream"

    fun fileName(now: Long = System.currentTimeMillis()): String =
        "sms-manager-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date(now)) + ".smsm"

    /** Writes a .smsm file. SMS text messages plus sorting, blocks, Quiet box and settings. */
    fun write(ctx: Context, out: OutputStream, pass: CharArray?, onProgress: (Int, Int) -> Unit = { _, _ -> }): Int {
        val db = Db.get(ctx)
        val sink = if (pass != null) Crypto.encrypting(out, pass) else out
        var count = 0
        ZipOutputStream(sink).use { zip ->
            val cr = ctx.contentResolver
            zip.putNextEntry(ZipEntry("messages.ndjson"))
            val total = try { cr.query(Telephony.Sms.CONTENT_URI, arrayOf("_id"), null, null, null)?.use { it.count } ?: 0 } catch (_: Exception) { 0 }
            cr.query(Telephony.Sms.CONTENT_URI, arrayOf("address", "body", "date", "date_sent", "type", "read", "sub_id", "locked"), null, null, "date ASC")?.use { c ->
                while (c.moveToNext()) {
                    val o = JSONObject()
                    o.put("a", c.getString(0) ?: ""); o.put("b", c.getString(1) ?: "")
                    o.put("d", c.getLong(2)); o.put("ds", c.getLong(3)); o.put("t", c.getInt(4))
                    o.put("r", c.getInt(5)); o.put("s", c.getInt(6)); o.put("l", c.getInt(7))
                    zip.write((o.toString() + "\n").toByteArray(Charsets.UTF_8))
                    count++
                    if (count % 500 == 0) onProgress(count, total)
                }
            }
            zip.closeEntry()
            val meta = JSONObject()
            meta.put("senders", JSONArray(db.exportSenders().map { JSONObject(it) }))
            meta.put("keywords", JSONArray(db.keywords()))
            meta.put("payee_tags", JSONArray(db.exportPayeeTags().map { JSONObject(it) }))
            meta.put("quiet", JSONArray(db.quiet().map { q -> JSONObject().apply { put("a", q.address); put("b", q.body); put("d", q.date); put("s", q.subId); put("why", q.reason) } }))
            meta.put("settings", JSONObject(Prefs(ctx).export()))
            zip.putNextEntry(ZipEntry("meta.json")); zip.write(meta.toString().toByteArray(Charsets.UTF_8)); zip.closeEntry()
            val man = JSONObject().apply {
                put("format", "smsm"); put("version", 1); put("app", "0.1"); put("created", System.currentTimeMillis())
                put("messages", count); put("encrypted", pass != null); put("device", Build.MODEL)
            }
            zip.putNextEntry(ZipEntry("manifest.json")); zip.write(man.toString().toByteArray(Charsets.UTF_8)); zip.closeEntry()
        }
        onProgress(count, count)
        return count
    }

    /** Back up to the chosen folder (automatic backups). Keeps the newest [keep] automatic files. */
    fun toFolder(ctx: Context, auto: Boolean): BackupResult {
        val prefs = Prefs(ctx)
        val tree = Uri.parse(prefs.backupFolder ?: throw IllegalStateException("No backup folder chosen"))
        val cr = ctx.contentResolver
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val name = fileName()
        val doc = DocumentsContract.createDocument(cr, parent, MIME, name) ?: throw IllegalStateException("Couldn't create the file")
        val pass = if (prefs.backupEncrypt) (Crypto.unwrap(prefs.wrappedPassphrase) ?: throw NeedPassphrase()) else null
        val n = try {
            cr.openOutputStream(doc, "w")!!.use { write(ctx, it, pass) }
        } catch (e: Exception) { try { DocumentsContract.deleteDocument(cr, doc) } catch (_: Exception) {}; throw e }
        val size = sizeOf(ctx, doc)
        val db = Db.get(ctx)
        db.logBackup(name, doc.toString(), size, n, pass != null, auto)
        if (auto) {
            val old = db.autoBackupUris().drop(prefs.backupKeep.coerceAtLeast(1))
            for ((id, u) in old) { try { DocumentsContract.deleteDocument(cr, Uri.parse(u)) } catch (_: Exception) {}; db.forgetBackup(id) }
        }
        record(ctx, name, n, pass != null)
        return BackupResult(name, doc, n, size)
    }

    fun record(ctx: Context, name: String, count: Int, enc: Boolean) {
        val prefs = Prefs(ctx)
        prefs.lastBackupAt = System.currentTimeMillis()
        prefs.lastBackupInfo = "$count messages" + (if (enc) " · locked" else "") + " · $name"
        prefs.lastBackupError = ""
    }

    fun sizeOf(ctx: Context, uri: Uri): Long = try {
        ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else 0L } ?: 0L
    } catch (_: Exception) { 0L }
}

/**
 * Reads backups into the phone's message store. Formats:
 * .smsm (this app, plain or locked), SMS Backup & Restore XML, SMS Import / Export zip (messages.ndjson).
 * Messages already on the phone (same time and text) are skipped.
 */
object Importer {
    class Row(val address: String, val body: String, val date: Long, val dateSent: Long, val type: Int, val read: Int, val sub: Int, val locked: Int)

    fun sniff(head: ByteArray): String = when {
        head.size >= 8 && head.copyOfRange(0, 8).contentEquals(Crypto.MAGIC) -> "locked"
        head.size >= 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() -> "zip"
        String(head, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r', '\t').startsWith("<") -> "xml"
        else -> "unknown"
    }

    fun run(ctx: Context, uri: Uri, pass: CharArray?, onProgress: (Int) -> Unit): ImportResult {
        val cr = ctx.contentResolver
        val raw = BufferedInputStream(cr.openInputStream(uri) ?: throw UnknownFormat(), 1 shl 16)
        raw.use { input ->
            input.mark(64)
            val head = ByteArray(16); val n = input.read(head); input.reset()
            val kind = sniff(if (n > 0) head.copyOf(n) else ByteArray(0))
            val existing = existingKeys(ctx)
            val sink = Sink(ctx, existing, onProgress)
            when (kind) {
                "locked" -> {
                    val p = pass ?: throw NeedPassphrase()
                    input.skip(8)
                    val plain = Crypto.decrypt(input, p)
                    readZip(ctx, plain.inputStream(), sink, true)
                    sink.flush(); return ImportResult(sink.added, sink.skipped, 0, "SMS Master backup")
                }
                "zip" -> {
                    val k = readZip(ctx, input, sink, false)
                    sink.flush(); return ImportResult(sink.added, sink.skipped, sink.mmsSkipped, k)
                }
                "xml" -> {
                    readXml(input, sink)
                    sink.flush(); return ImportResult(sink.added, sink.skipped, sink.mmsSkipped, "SMS Backup & Restore file")
                }
                else -> throw UnknownFormat()
            }
        }
    }

    private fun existingKeys(ctx: Context): HashSet<String> {
        val s = HashSet<String>()
        try {
            ctx.contentResolver.query(Telephony.Sms.CONTENT_URI, arrayOf("date", "body"), null, null, null)?.use { c ->
                while (c.moveToNext()) s.add(key(c.getLong(0), c.getString(1) ?: ""))
            }
        } catch (_: Exception) {}
        return s
    }

    fun key(date: Long, body: String) = (date / 1000).toString() + "|" + body.trim().hashCode()

    class Sink(val ctx: Context, val existing: HashSet<String>, val onProgress: (Int) -> Unit) {
        var added = 0; var skipped = 0; var mmsSkipped = 0
        private val batch = ArrayList<ContentValues>()
        fun add(r: Row) {
            if (r.body.isEmpty() && r.address.isEmpty()) { skipped++; return }
            val k = key(r.date, r.body)
            if (!existing.add(k)) { skipped++; return }
            batch.add(ContentValues().apply {
                put("address", r.address); put("body", r.body); put("date", r.date); put("date_sent", r.dateSent)
                put("type", if (r.type in 1..6) r.type else 1); put("read", r.read); put("seen", 1); put("locked", r.locked)
                if (r.sub >= 0) put("sub_id", r.sub)
            })
            if (batch.size >= 200) flush()
        }
        fun flush() {
            if (batch.isEmpty()) return
            added += ctx.contentResolver.bulkInsert(Telephony.Sms.CONTENT_URI, batch.toTypedArray())
            batch.clear()
            onProgress(added)
        }
    }

    private fun readZip(ctx: Context, input: InputStream, sink: Sink, ours: Boolean): String {
        var kind = if (ours) "SMS Master backup" else "SMS Import / Export file"
        var metaText: String? = null
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                when (e.name.substringAfterLast('/')) {
                    "messages.ndjson" -> {
                        val r = BufferedReader(InputStreamReader(zip, Charsets.UTF_8))
                        while (true) {
                            val line = r.readLine() ?: break
                            if (line.isBlank()) continue
                            val o = try { JSONObject(line) } catch (_: Exception) { continue }
                            if (o.has("a") && o.has("t")) {
                                sink.add(Row(o.optString("a"), o.optString("b"), o.optLong("d"), o.optLong("ds"), o.optInt("t", 1), o.optInt("r", 1), o.optInt("s", -1), o.optInt("l", 0)))
                            } else if (o.has("m_type") || o.has("__parts") || o.has("parts")) {
                                sink.mmsSkipped++
                            } else if (o.has("body") || o.has("address")) {
                                sink.add(Row(str(o, "address"), str(o, "body"), num(o, "date"), num(o, "date_sent"), num(o, "type").toInt().takeIf { it > 0 } ?: 1,
                                    num(o, "read", 1).toInt(), num(o, "sub_id", -1).toInt(), num(o, "locked").toInt()))
                            }
                        }
                    }
                    "meta.json" -> metaText = String(zip.readBytes(), Charsets.UTF_8)
                    "manifest.json" -> { val m = try { JSONObject(String(zip.readBytes(), Charsets.UTF_8)) } catch (_: Exception) { null }; if (m?.optString("format") == "smsm") kind = "SMS Master backup" }
                }
                zip.closeEntry()
            }
        }
        if (kind == "SMS Master backup") metaText?.let { restoreMeta(ctx, it) }
        return kind
    }

    private fun str(o: JSONObject, k: String) = if (o.isNull(k)) "" else o.optString(k, "")
    private fun num(o: JSONObject, k: String, def: Long = 0): Long = if (!o.has(k) || o.isNull(k)) def else (o.opt(k)).let { v ->
        when (v) { is Number -> v.toLong(); is String -> v.toLongOrNull() ?: def; else -> def }
    }

    private fun restoreMeta(ctx: Context, text: String) {
        val m = try { JSONObject(text) } catch (_: Exception) { return }
        val db = Db.get(ctx)
        m.optJSONArray("senders")?.let { a ->
            for (i in 0 until a.length()) { val s = a.optJSONObject(i) ?: continue
                db.importSender(s.optString("key"), s.optString("bucket").takeIf { Bucket.of(it) != null }, s.optBoolean("pinned"), s.optBoolean("blocked"), s.optBoolean("spam"), s.optBoolean("spam_ok")) }
        }
        m.optJSONArray("keywords")?.let { a -> for (i in 0 until a.length()) db.addKeyword(a.optString(i)) }
        // 0.8: payee re-tags. Older backups have none, which is fine.
        m.optJSONArray("payee_tags")?.let { a ->
            for (i in 0 until a.length()) { val t = a.optJSONObject(i) ?: continue
                val cat = t.optString("category").takeIf { `in`.acmpro.smsmaster.core.Spend.Category.of(it) != null } ?: continue
                val key = t.optString("key").takeIf { it.isNotEmpty() } ?: continue
                db.setPayeeTag(key, t.optString("payee", key), cat) }
        }
        m.optJSONArray("quiet")?.let { a ->
            val have = db.quiet().map { it.date.toString() + it.body.hashCode() }.toHashSet()
            for (i in 0 until a.length()) { val q = a.optJSONObject(i) ?: continue
                if (have.add(q.optLong("d").toString() + q.optString("b").hashCode())) db.putQuiet(q.optString("a"), q.optString("b"), q.optLong("d"), q.optInt("s", -1), q.optString("why")) }
        }
        m.optJSONObject("settings")?.let { s ->
            val map = HashMap<String, Any?>(); val it = s.keys(); while (it.hasNext()) { val k = it.next(); map[k] = s.opt(k) }
            Prefs(ctx).import(map)
        }
    }

    private fun readXml(input: InputStream, sink: Sink) {
        val p = android.util.Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(input, null)
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (p.name) {
                    "sms" -> {
                        fun a(n: String) = p.getAttributeValue(null, n)
                        val body = a("body") ?: ""
                        sink.add(Row(a("address")?.takeIf { it != "null" } ?: "", body,
                            a("date")?.toLongOrNull() ?: 0L, a("date_sent")?.toLongOrNull() ?: 0L,
                            a("type")?.toIntOrNull() ?: 1, a("read")?.toIntOrNull() ?: 1,
                            a("sub_id")?.toIntOrNull() ?: -1, a("locked")?.toIntOrNull() ?: 0))
                    }
                    "mms" -> sink.mmsSkipped++
                }
            }
            ev = p.next()
        }
    }
}
