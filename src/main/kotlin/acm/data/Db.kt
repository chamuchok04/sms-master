package `in`.acmpro.smsmaster.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import `in`.acmpro.smsmaster.core.Bucket
import `in`.acmpro.smsmaster.core.MoneyEvent
import `in`.acmpro.smsmaster.core.PlanEvent

/**
 * SMS Master's own index. Message content stays in Android's SMS store (the source of truth);
 * this database keeps only what we derive or what the user decides: buckets, pins, blocks, codes,
 * the Quiet box and the backup log.
 */
class Db private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "smsm.db", null, 5) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE senders (key TEXT PRIMARY KEY, auto_bucket TEXT, user_bucket TEXT, pinned INTEGER NOT NULL DEFAULT 0, blocked INTEGER NOT NULL DEFAULT 0, updated INTEGER NOT NULL DEFAULT 0, spam INTEGER NOT NULL DEFAULT 0, spam_ok INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE codes (sms_id INTEGER PRIMARY KEY, address TEXT, sender_key TEXT, code TEXT NOT NULL, label TEXT, date INTEGER NOT NULL, valid_until INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX codes_date ON codes(date)")
        db.execSQL("CREATE TABLE quiet (id INTEGER PRIMARY KEY AUTOINCREMENT, address TEXT, body TEXT, date INTEGER NOT NULL, sub_id INTEGER NOT NULL DEFAULT -1, reason TEXT)")
        db.execSQL("CREATE TABLE keywords (word TEXT PRIMARY KEY, created INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE backups (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, uri TEXT, created INTEGER NOT NULL, size INTEGER, count INTEGER, encrypted INTEGER NOT NULL DEFAULT 0, auto INTEGER NOT NULL DEFAULT 0)")
        createV2(db)
    }

    /** Tables added in 0.2. Used by onCreate and by the upgrade from 0.1. */
    private fun createV2(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS pinned_msgs (sms_id INTEGER PRIMARY KEY, thread_id INTEGER, address TEXT, body TEXT, date INTEGER NOT NULL, pinned_at INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS money (sms_id INTEGER PRIMARY KEY, kind TEXT NOT NULL, who TEXT, account TEXT, amount INTEGER NOT NULL, due INTEGER, min_due INTEGER, date INTEGER NOT NULL, sender_key TEXT)")
        db.execSQL("CREATE INDEX IF NOT EXISTS money_date ON money(date)")
        db.execSQL("CREATE TABLE IF NOT EXISTS plans (sms_id INTEGER PRIMARY KEY, kind TEXT NOT NULL, title TEXT, ref TEXT, status TEXT, at INTEGER, date INTEGER NOT NULL, thread_id INTEGER)")
        db.execSQL("CREATE TABLE IF NOT EXISTS reminded (item TEXT PRIMARY KEY, at INTEGER NOT NULL)")
        createV3(db)
    }

    /** Upgrades keep every row: the user's pins, blocks, Move to rules and OTP list all stay. */
    /** 0.6: the latest balance each bank message reports, for the Bank balances card in Money. */
    private fun createV3(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS balances (sms_id INTEGER PRIMARY KEY, bank TEXT NOT NULL, bank_name TEXT, bank_short TEXT, account TEXT, amount INTEGER NOT NULL, date INTEGER NOT NULL, thread_id INTEGER, sender_key TEXT)")
        db.execSQL("CREATE INDEX IF NOT EXISTS balances_date ON balances(date)")
        createV4(db)
        createV5(db)
    }

    /**
     * 0.8: each debit's payee, its built-in category and whether it's left out of the chart
     * (card bill payments, transfers to your own account), plus the user's own re-tags per payee.
     */
    private fun createV4(db: SQLiteDatabase) {
        val cols = db.rawQuery("PRAGMA table_info(money)", null).use { c -> val l = HashSet<String>(); while (c.moveToNext()) l.add(c.getString(1)); l }
        if ("payee" !in cols) db.execSQL("ALTER TABLE money ADD COLUMN payee TEXT")
        if ("category" !in cols) db.execSQL("ALTER TABLE money ADD COLUMN category TEXT")
        if ("skip" !in cols) db.execSQL("ALTER TABLE money ADD COLUMN skip TEXT")
        db.execSQL("CREATE TABLE IF NOT EXISTS payee_tags (payee_key TEXT PRIMARY KEY, category TEXT NOT NULL, payee TEXT, at INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            val cols = db.rawQuery("PRAGMA table_info(senders)", null).use { c -> val l = HashSet<String>(); while (c.moveToNext()) l.add(c.getString(1)); l }
            if ("spam" !in cols) db.execSQL("ALTER TABLE senders ADD COLUMN spam INTEGER NOT NULL DEFAULT 0")
            if ("spam_ok" !in cols) db.execSQL("ALTER TABLE senders ADD COLUMN spam_ok INTEGER NOT NULL DEFAULT 0")
            createV2(db)
        }
        if (oldVersion < 3) createV3(db)
        if (oldVersion < 4) createV4(db)
        if (oldVersion < 5) createV5(db)
    }

    /** 1.0: archived senders and the estimated-validity flag on OTPs. */
    private fun createV5(db: SQLiteDatabase) {
        fun cols(t: String) = db.rawQuery("PRAGMA table_info($t)", null).use { c -> val l = HashSet<String>(); while (c.moveToNext()) l.add(c.getString(1)); l }
        if ("archived" !in cols("senders")) db.execSQL("ALTER TABLE senders ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
        if ("estimated" !in cols("codes")) db.execSQL("ALTER TABLE codes ADD COLUMN estimated INTEGER NOT NULL DEFAULT 0")
        db.execSQL("CREATE TABLE IF NOT EXISTS reminder_state (item TEXT PRIMARY KEY, state TEXT NOT NULL, at INTEGER NOT NULL)")
    }

    // ---- senders ----
    data class SenderRow(val key: String, val auto: Bucket?, val user: Bucket?, val pinned: Boolean, val blocked: Boolean, val spam: Boolean = false, val spamOk: Boolean = false, val archived: Boolean = false) {
        val bucket: Bucket get() = if (blocked) Bucket.QUIET else user ?: auto ?: Bucket.UPDATES
    }

    fun allSenders(): HashMap<String, SenderRow> {
        val out = HashMap<String, SenderRow>()
        readableDatabase.rawQuery("SELECT key, auto_bucket, user_bucket, pinned, blocked, spam, spam_ok, archived FROM senders", null).use { c ->
            while (c.moveToNext()) {
                val k = c.getString(0)
                out[k] = SenderRow(k, Bucket.of(c.getString(1)), Bucket.of(c.getString(2)), c.getInt(3) == 1, c.getInt(4) == 1, c.getInt(5) == 1, c.getInt(6) == 1, c.getInt(7) == 1)
            }
        }
        return out
    }

    fun sender(key: String): SenderRow? =
        readableDatabase.rawQuery("SELECT key, auto_bucket, user_bucket, pinned, blocked, spam, spam_ok, archived FROM senders WHERE key=?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) SenderRow(c.getString(0), Bucket.of(c.getString(1)), Bucket.of(c.getString(2)), c.getInt(3) == 1, c.getInt(4) == 1, c.getInt(5) == 1, c.getInt(6) == 1, c.getInt(7) == 1) else null
        }

    private fun ensure(db: SQLiteDatabase, key: String) {
        db.execSQL("INSERT OR IGNORE INTO senders(key, updated) VALUES (?, ?)", arrayOf<Any>(key, System.currentTimeMillis()))
    }

    fun setAuto(key: String, b: Bucket) {
        val db = writableDatabase
        ensure(db, key)
        db.execSQL("UPDATE senders SET auto_bucket=?, updated=? WHERE key=?", arrayOf<Any>(b.key, System.currentTimeMillis(), key))
    }

    fun setAutoBatch(map: Map<String, Bucket>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for ((k, b) in map) {
                ensure(db, k)
                db.execSQL("UPDATE senders SET auto_bucket=? WHERE key=?", arrayOf<Any>(b.key, k))
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun setUser(key: String, b: Bucket?) {
        val db = writableDatabase
        ensure(db, key)
        db.execSQL("UPDATE senders SET user_bucket=?, updated=? WHERE key=?", arrayOf<Any?>(b?.key, System.currentTimeMillis(), key))
    }

    fun setArchived(key: String, on: Boolean) {
        val db = writableDatabase
        ensure(db, key)
        db.execSQL("UPDATE senders SET archived=? WHERE key=?", arrayOf<Any>(if (on) 1 else 0, key))
    }

    /** Plan kinds per conversation, so the inbox can file a sender under Travel or Deliveries. */
    fun planThreadKinds(): HashMap<Long, HashSet<String>> = readableDatabase.rawQuery("SELECT DISTINCT thread_id, kind FROM plans", null).use { c ->
        val m = HashMap<Long, HashSet<String>>(); while (c.moveToNext()) m.getOrPut(c.getLong(0)) { HashSet() }.add(c.getString(1)); m
    }

    // ---- reminder state (done or dismissed), keyed by a stable item id ----
    fun reminderStates(): HashMap<String, String> = readableDatabase.rawQuery("SELECT item, state FROM reminder_state", null).use { c ->
        val m = HashMap<String, String>(); while (c.moveToNext()) m[c.getString(0)] = c.getString(1); m
    }
    fun setReminderState(item: String, state: String?) {
        if (state == null) writableDatabase.delete("reminder_state", "item=?", arrayOf(item))
        else writableDatabase.execSQL("INSERT OR REPLACE INTO reminder_state(item, state, at) VALUES (?, ?, ?)", arrayOf<Any>(item, state, System.currentTimeMillis()))
    }

    fun setPinned(key: String, on: Boolean) {
        val db = writableDatabase
        ensure(db, key)
        db.execSQL("UPDATE senders SET pinned=? WHERE key=?", arrayOf<Any>(if (on) 1 else 0, key))
    }

    fun setBlocked(key: String, on: Boolean) {
        val db = writableDatabase
        ensure(db, key)
        db.execSQL("UPDATE senders SET blocked=? WHERE key=?", arrayOf<Any>(if (on) 1 else 0, key))
    }

    /** Flag or restore a sender as spam. Restoring also records "not spam" so it isn't suggested again. */
    fun setSpam(key: String, on: Boolean) {
        val db = writableDatabase
        ensure(db, key)
        db.execSQL("UPDATE senders SET spam=?, spam_ok=?, updated=? WHERE key=?", arrayOf<Any>(if (on) 1 else 0, if (on) 0 else 1, System.currentTimeMillis(), key))
    }

    fun setNotSpam(key: String) {
        val db = writableDatabase
        ensure(db, key)
        db.execSQL("UPDATE senders SET spam_ok=1 WHERE key=?", arrayOf<Any>(key))
    }

    fun spamKeys(): List<String> = readableDatabase.rawQuery("SELECT key FROM senders WHERE spam=1 ORDER BY updated DESC", null).use { c ->
        val l = ArrayList<String>(); while (c.moveToNext()) l.add(c.getString(0)); l
    }

    fun otpSenderKeys(): HashSet<String> = readableDatabase.rawQuery("SELECT DISTINCT sender_key FROM codes", null).use { c ->
        val l = HashSet<String>(); while (c.moveToNext()) c.getString(0)?.let { l.add(it) }; l
    }

    // ---- pinned messages ----
    data class PinnedMsg(val smsId: Long, val threadId: Long, val address: String, val body: String, val date: Long)

    fun pinMessage(m: PinnedMsg, on: Boolean) {
        if (on) writableDatabase.insertWithOnConflict("pinned_msgs", null, ContentValues().apply {
            put("sms_id", m.smsId); put("thread_id", m.threadId); put("address", m.address); put("body", m.body); put("date", m.date); put("pinned_at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
        else writableDatabase.delete("pinned_msgs", "sms_id=?", arrayOf(m.smsId.toString()))
    }

    fun pinnedMessages(): List<PinnedMsg> = readableDatabase.rawQuery("SELECT sms_id, thread_id, address, body, date FROM pinned_msgs ORDER BY pinned_at DESC", null).use { c ->
        val l = ArrayList<PinnedMsg>()
        while (c.moveToNext()) l.add(PinnedMsg(c.getLong(0), c.getLong(1), c.getString(2) ?: "", c.getString(3) ?: "", c.getLong(4)))
        l
    }

    fun pinnedMessageIds(): HashSet<Long> = readableDatabase.rawQuery("SELECT sms_id FROM pinned_msgs", null).use { c ->
        val l = HashSet<Long>(); while (c.moveToNext()) l.add(c.getLong(0)); l
    }

    // ---- money and plans (derived from messages; rebuilt any time) ----
    data class MoneyRow(val smsId: Long, val kind: MoneyEvent.Kind, val who: String, val account: String?, val amount: Long, val due: Long?, val minDue: Long?, val date: Long, val senderKey: String,
                        val payee: String? = null, val category: String? = null, val skip: String? = null, val threadId: Long = 0)

    fun putMoney(rows: List<MoneyRow>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (r in rows) db.insertWithOnConflict("money", null, ContentValues().apply {
                put("sms_id", r.smsId); put("kind", r.kind.key); put("who", r.who); put("account", r.account); put("amount", r.amount)
                put("due", r.due); put("min_due", r.minDue); put("date", r.date); put("sender_key", r.senderKey)
                put("payee", r.payee); put("category", r.category); put("skip", r.skip)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun money(since: Long): List<MoneyRow> = readableDatabase.rawQuery(
        "SELECT sms_id, kind, who, account, amount, due, min_due, date, sender_key, payee, category, skip FROM money WHERE date >= ? ORDER BY date DESC", arrayOf(since.toString())
    ).use { c ->
        val l = ArrayList<MoneyRow>()
        while (c.moveToNext()) {
            val k = MoneyEvent.Kind.of(c.getString(1)) ?: continue
            l.add(MoneyRow(c.getLong(0), k, c.getString(2) ?: "", c.getString(3), c.getLong(4),
                if (c.isNull(5)) null else c.getLong(5), if (c.isNull(6)) null else c.getLong(6), c.getLong(7), c.getString(8) ?: "",
                c.getString(9), c.getString(10), c.getString(11)))
        }
        l
    }

    /** The user's own category per payee key. Kept when derived rows are rebuilt, and in backups. */
    fun payeeTags(): HashMap<String, String> = readableDatabase.rawQuery("SELECT payee_key, category FROM payee_tags", null).use { c ->
        val m = HashMap<String, String>(); while (c.moveToNext()) m[c.getString(0)] = c.getString(1); m
    }

    fun setPayeeTag(key: String, payee: String, category: String?) {
        if (category == null) writableDatabase.delete("payee_tags", "payee_key=?", arrayOf(key))
        else writableDatabase.insertWithOnConflict("payee_tags", null, ContentValues().apply {
            put("payee_key", key); put("category", category); put("payee", payee); put("at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun exportPayeeTags(): List<Map<String, Any?>> = readableDatabase.rawQuery("SELECT payee_key, category, payee, at FROM payee_tags", null).use { c ->
        val l = ArrayList<Map<String, Any?>>()
        while (c.moveToNext()) l.add(mapOf("key" to c.getString(0), "category" to c.getString(1), "payee" to c.getString(2), "at" to c.getLong(3)))
        l
    }

    fun moneySenderKinds(): HashMap<String, HashSet<MoneyEvent.Kind>> = readableDatabase.rawQuery("SELECT DISTINCT sender_key, kind FROM money", null).use { c ->
        val m = HashMap<String, HashSet<MoneyEvent.Kind>>()
        while (c.moveToNext()) { val k = MoneyEvent.Kind.of(c.getString(1)) ?: continue; m.getOrPut(c.getString(0) ?: "") { HashSet() }.add(k) }
        m
    }

    data class PlanRow(val smsId: Long, val kind: PlanEvent.Kind, val title: String, val ref: String?, val status: String, val at: Long?, val date: Long, val threadId: Long)

    fun putPlans(rows: List<PlanRow>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (r in rows) db.insertWithOnConflict("plans", null, ContentValues().apply {
                put("sms_id", r.smsId); put("kind", r.kind.key); put("title", r.title); put("ref", r.ref); put("status", r.status)
                put("at", r.at); put("date", r.date); put("thread_id", r.threadId)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun plans(since: Long): List<PlanRow> = readableDatabase.rawQuery(
        "SELECT sms_id, kind, title, ref, status, at, date, thread_id FROM plans WHERE date >= ? OR at >= ? ORDER BY date DESC", arrayOf(since.toString(), since.toString())
    ).use { c ->
        val l = ArrayList<PlanRow>()
        while (c.moveToNext()) {
            val k = PlanEvent.Kind.of(c.getString(1)) ?: continue
            l.add(PlanRow(c.getLong(0), k, c.getString(2) ?: "", c.getString(3), c.getString(4) ?: "", if (c.isNull(5)) null else c.getLong(5), c.getLong(6), c.getLong(7)))
        }
        l
    }

    fun clearDerived() { writableDatabase.delete("money", null, null); writableDatabase.delete("plans", null, null); writableDatabase.delete("balances", null, null) }

    data class BalanceRow(val smsId: Long, val bankKey: String, val bankName: String, val bankShort: String, val account: String?, val amount: Long, val date: Long, val threadId: Long, val senderKey: String)

    fun putBalances(rows: List<BalanceRow>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (r in rows) db.insertWithOnConflict("balances", null, ContentValues().apply {
                put("sms_id", r.smsId); put("bank", r.bankKey); put("bank_name", r.bankName); put("bank_short", r.bankShort); put("account", r.account)
                put("amount", r.amount); put("date", r.date); put("thread_id", r.threadId); put("sender_key", r.senderKey)
            }, SQLiteDatabase.CONFLICT_REPLACE)
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun balances(since: Long): List<BalanceRow> = readableDatabase.rawQuery(
        "SELECT sms_id, bank, bank_name, bank_short, account, amount, date, thread_id, sender_key FROM balances WHERE date >= ? ORDER BY date DESC", arrayOf(since.toString())
    ).use { c ->
        val l = ArrayList<BalanceRow>()
        while (c.moveToNext()) l.add(BalanceRow(c.getLong(0), c.getString(1), c.getString(2) ?: c.getString(1), c.getString(3) ?: c.getString(1), c.getString(4),
            c.getLong(5), c.getLong(6), c.getLong(7), c.getString(8) ?: ""))
        l
    }

    fun wasReminded(item: String): Boolean = readableDatabase.rawQuery("SELECT 1 FROM reminded WHERE item=?", arrayOf(item)).use { it.moveToFirst() }
    fun markReminded(item: String) { writableDatabase.execSQL("INSERT OR REPLACE INTO reminded(item, at) VALUES (?, ?)", arrayOf<Any>(item, System.currentTimeMillis())) }

    fun blockedKeys(): List<String> = readableDatabase.rawQuery("SELECT key FROM senders WHERE blocked=1 ORDER BY key", null).use { c ->
        val l = ArrayList<String>(); while (c.moveToNext()) l.add(c.getString(0)); l
    }

    // ---- codes ----
    data class CodeRow(val smsId: Long, val address: String, val code: String, val label: String, val date: Long, val validUntil: Long, val estimated: Boolean = false)

    fun putCode(r: CodeRow, senderKey: String) {
        writableDatabase.insertWithOnConflict("codes", null, ContentValues().apply {
            put("sms_id", r.smsId); put("address", r.address); put("sender_key", senderKey); put("code", r.code)
            put("label", r.label); put("date", r.date); put("valid_until", r.validUntil); put("estimated", if (r.estimated) 1 else 0)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun putCodes(rows: List<Pair<CodeRow, String>>) {
        val db = writableDatabase
        db.beginTransaction()
        try { for ((r, k) in rows) putCode(r, k); db.setTransactionSuccessful() } finally { db.endTransaction() }
    }

    fun codes(limit: Int = 50): List<CodeRow> = readableDatabase.rawQuery(
        "SELECT sms_id, address, code, label, date, valid_until, estimated FROM codes ORDER BY date DESC LIMIT $limit", null
    ).use { c ->
        val l = ArrayList<CodeRow>()
        while (c.moveToNext()) l.add(CodeRow(c.getLong(0), c.getString(1) ?: "", c.getString(2), c.getString(3) ?: "", c.getLong(4), c.getLong(5), c.getInt(6) == 1))
        l
    }

    fun codeFor(smsId: Long): CodeRow? = readableDatabase.rawQuery(
        "SELECT sms_id, address, code, label, date, valid_until, estimated FROM codes WHERE sms_id=?", arrayOf(smsId.toString())
    ).use { c -> if (c.moveToFirst()) CodeRow(c.getLong(0), c.getString(1) ?: "", c.getString(2), c.getString(3) ?: "", c.getLong(4), c.getLong(5), c.getInt(6) == 1) else null }

    fun codeIdsOlderThan(t: Long): List<Long> = readableDatabase.rawQuery("SELECT sms_id FROM codes WHERE date < ?", arrayOf(t.toString())).use { c ->
        val l = ArrayList<Long>(); while (c.moveToNext()) l.add(c.getLong(0)); l
    }

    fun deleteCodes(ids: Collection<Long>) {
        val db = writableDatabase
        db.beginTransaction()
        try { for (id in ids) db.delete("codes", "sms_id=?", arrayOf(id.toString())); db.setTransactionSuccessful() } finally { db.endTransaction() }
    }

    fun codeCount(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM codes", null).use { c -> c.moveToFirst(); c.getInt(0) }

    // ---- quiet box ----
    data class QuietRow(val id: Long, val address: String, val body: String, val date: Long, val subId: Int, val reason: String)

    fun putQuiet(address: String, body: String, date: Long, subId: Int, reason: String) {
        writableDatabase.insert("quiet", null, ContentValues().apply {
            put("address", address); put("body", body); put("date", date); put("sub_id", subId); put("reason", reason)
        })
    }

    fun quiet(): List<QuietRow> = readableDatabase.rawQuery("SELECT id, address, body, date, sub_id, reason FROM quiet ORDER BY date DESC LIMIT 500", null).use { c ->
        val l = ArrayList<QuietRow>()
        while (c.moveToNext()) l.add(QuietRow(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3), c.getInt(4), c.getString(5) ?: ""))
        l
    }

    fun deleteQuiet(id: Long) { writableDatabase.delete("quiet", "id=?", arrayOf(id.toString())) }
    fun emptyQuietOlderThan(t: Long): Int = writableDatabase.delete("quiet", "date < ?", arrayOf(t.toString()))

    // ---- keywords ----
    fun keywords(): List<String> = readableDatabase.rawQuery("SELECT word FROM keywords ORDER BY word", null).use { c ->
        val l = ArrayList<String>(); while (c.moveToNext()) l.add(c.getString(0)); l
    }
    fun addKeyword(w: String) { writableDatabase.execSQL("INSERT OR IGNORE INTO keywords(word, created) VALUES (?, ?)", arrayOf<Any>(w.trim().lowercase(), System.currentTimeMillis())) }
    fun removeKeyword(w: String) { writableDatabase.delete("keywords", "word=?", arrayOf(w)) }

    // ---- backups ----
    fun logBackup(name: String, uri: String, size: Long, count: Int, encrypted: Boolean, auto: Boolean) {
        writableDatabase.insert("backups", null, ContentValues().apply {
            put("name", name); put("uri", uri); put("created", System.currentTimeMillis()); put("size", size)
            put("count", count); put("encrypted", if (encrypted) 1 else 0); put("auto", if (auto) 1 else 0)
        })
    }

    fun autoBackupUris(): List<Pair<Long, String>> = readableDatabase.rawQuery("SELECT id, uri FROM backups WHERE auto=1 ORDER BY created DESC", null).use { c ->
        val l = ArrayList<Pair<Long, String>>(); while (c.moveToNext()) l.add(c.getLong(0) to c.getString(1)); l
    }
    fun forgetBackup(id: Long) { writableDatabase.delete("backups", "id=?", arrayOf(id.toString())) }

    // ---- export / import of user decisions (for .smsm backups) ----
    fun exportSenders(): List<Map<String, Any?>> = readableDatabase.rawQuery(
        "SELECT key, user_bucket, pinned, blocked, spam, spam_ok FROM senders WHERE user_bucket IS NOT NULL OR pinned=1 OR blocked=1 OR spam=1 OR spam_ok=1", null
    ).use { c ->
        val l = ArrayList<Map<String, Any?>>()
        while (c.moveToNext()) l.add(mapOf("key" to c.getString(0), "bucket" to c.getString(1), "pinned" to (c.getInt(2) == 1), "blocked" to (c.getInt(3) == 1),
            "spam" to (c.getInt(4) == 1), "spam_ok" to (c.getInt(5) == 1)))
        l
    }

    fun importSender(key: String, bucket: String?, pinned: Boolean, blocked: Boolean, spam: Boolean = false, spamOk: Boolean = false) {
        val db = writableDatabase
        ensure(db, key)
        if (spam) db.execSQL("UPDATE senders SET spam=1 WHERE key=?", arrayOf<Any>(key))
        if (spamOk) db.execSQL("UPDATE senders SET spam_ok=1 WHERE key=?", arrayOf<Any>(key))
        if (bucket != null) db.execSQL("UPDATE senders SET user_bucket=? WHERE key=?", arrayOf<Any>(bucket, key))
        if (pinned) db.execSQL("UPDATE senders SET pinned=1 WHERE key=?", arrayOf<Any>(key))
        if (blocked) db.execSQL("UPDATE senders SET blocked=1 WHERE key=?", arrayOf<Any>(key))
    }

    companion object {
        @Volatile private var inst: Db? = null
        fun get(ctx: Context): Db = inst ?: synchronized(this) { inst ?: Db(ctx.applicationContext).also { inst = it } }
    }
}
