import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri

/** In-memory stand-in for the phone's SMS/MMS store (authorities sms, mms, mms-sms), test only. */
class FakeTelephony : ContentProvider() {
    companion object { var dbOrNull: SQLiteDatabase? = null; val db: SQLiteDatabase get() = dbOrNull!! }

    override fun onCreate(): Boolean {
        if (dbOrNull == null) {
            dbOrNull = SQLiteDatabase.create(null)
            db.execSQL("CREATE TABLE sms(_id INTEGER PRIMARY KEY AUTOINCREMENT, thread_id INTEGER, address TEXT, body TEXT, date INTEGER, date_sent INTEGER, type INTEGER DEFAULT 1, read INTEGER DEFAULT 0, seen INTEGER DEFAULT 0, sub_id INTEGER DEFAULT -1, locked INTEGER DEFAULT 0, status INTEGER DEFAULT -1)")
            db.execSQL("CREATE TABLE mms(_id INTEGER PRIMARY KEY AUTOINCREMENT, thread_id INTEGER, date INTEGER, msg_box INTEGER, read INTEGER, seen INTEGER, sub_id INTEGER)")
            db.execSQL("CREATE TABLE part(_id INTEGER PRIMARY KEY AUTOINCREMENT, mid INTEGER, ct TEXT, text TEXT)")
            db.execSQL("CREATE TABLE canon(_id INTEGER PRIMARY KEY AUTOINCREMENT, address TEXT UNIQUE)")
            db.execSQL("CREATE TABLE threads(_id INTEGER PRIMARY KEY AUTOINCREMENT, recipient_ids TEXT UNIQUE)")
        }
        return true
    }

    private fun canonId(a: String): Long {
        db.query("canon", arrayOf("_id"), "address=?", arrayOf(a), null, null, null).use { if (it.moveToFirst()) return it.getLong(0) }
        return db.insert("canon", null, ContentValues().apply { put("address", a) })
    }

    fun threadFor(addrs: List<String>): Long {
        val ids = addrs.map { canonId(it) }.sorted().joinToString(" ")
        db.query("threads", arrayOf("_id"), "recipient_ids=?", arrayOf(ids), null, null, null).use { if (it.moveToFirst()) return it.getLong(0) }
        return db.insert("threads", null, ContentValues().apply { put("recipient_ids", ids) })
    }

    private fun idOf(uri: Uri): Long? = uri.lastPathSegment?.toLongOrNull()

    override fun query(uri: Uri, proj: Array<out String>?, sel: String?, args: Array<out String>?, sort: String?): Cursor? {
        val auth = uri.authority
        val path = uri.pathSegments
        if (auth == "mms-sms") {
            when (path.firstOrNull()) {
                "canonical-addresses" -> return db.query("canon", proj, sel, args, null, null, sort)
                "threadID" -> {
                    val r = uri.getQueryParameters("recipient")
                    return MatrixCursor(arrayOf("_id")).apply { addRow(arrayOf<Any>(threadFor(r))) }
                }
                "conversations" -> return db.rawQuery(
                    "SELECT t._id AS _id, MAX(s.date) AS date, COUNT(s._id) AS message_count, t.recipient_ids AS recipient_ids, " +
                        "(SELECT body FROM sms x WHERE x.thread_id=t._id ORDER BY date DESC LIMIT 1) AS snippet, MIN(s.read) AS read " +
                        "FROM threads t LEFT JOIN sms s ON s.thread_id=t._id GROUP BY t._id ORDER BY date DESC", null)
            }
            return null
        }
        if (auth == "mms") {
            if (path.size >= 1 && path[0] == "part") return db.query("part", proj, sel, args, null, null, sort)
            if (path.size >= 2 && path[1] == "addr") return MatrixCursor(arrayOf("address", "type"))
            return db.query("mms", proj, sel, args, null, null, sort)
        }
        // sms
        var s = sel; var a = args
        idOf(uri)?.let { id -> s = (if (s != null) "($s) AND " else "") + "_id=$id" }
        if (path.firstOrNull() == "inbox") s = (if (s != null) "($s) AND " else "") + "type=1"
        var limit: String? = null
        var order = sort
        if (order != null && order.contains("LIMIT")) { limit = order.substringAfter("LIMIT").trim(); order = order.substringBefore("LIMIT").trim() }
        return db.query("sms", proj, s, a, null, null, order, limit)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        val v = ContentValues(values)
        if (uri.authority == "mms") return null
        if (uri.pathSegments.firstOrNull() == "inbox") v.put("type", 1)
        if (!v.containsKey("thread_id") || (v.getAsLong("thread_id") ?: 0) <= 0) v.put("thread_id", threadFor(listOf(v.getAsString("address") ?: "")))
        val id = db.insert("sms", null, v)
        return Uri.parse("content://sms/$id")
    }

    override fun update(uri: Uri, values: ContentValues?, sel: String?, args: Array<out String>?): Int {
        if (uri.authority != "sms") return 0
        var s = sel
        idOf(uri)?.let { id -> s = (if (s != null) "($s) AND " else "") + "_id=$id" }
        return db.update("sms", values, s, args)
    }

    override fun delete(uri: Uri, sel: String?, args: Array<out String>?): Int {
        if (uri.authority == "mms-sms" || uri.pathSegments.firstOrNull() == "conversations") {
            val id = idOf(uri) ?: return 0
            return db.delete("sms", "thread_id=$id", null)
        }
        if (uri.authority != "sms") return 0
        var s = sel
        idOf(uri)?.let { id -> s = (if (s != null) "($s) AND " else "") + "_id=$id" }
        return db.delete("sms", s, args)
    }

    override fun getType(uri: Uri): String? = null
}
