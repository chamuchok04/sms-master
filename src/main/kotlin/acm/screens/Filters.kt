package `in`.acmpro.smsmaster.screens

import android.app.DatePickerDialog
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.Screen
import `in`.acmpro.smsmaster.core.CodeDetector
import `in`.acmpro.smsmaster.core.Rupees
import `in`.acmpro.smsmaster.core.Semantic
import `in`.acmpro.smsmaster.core.Sender
import `in`.acmpro.smsmaster.core.Tag
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Contacts
import `in`.acmpro.smsmaster.data.Db
import `in`.acmpro.smsmaster.data.Msg
import `in`.acmpro.smsmaster.data.Sims
import `in`.acmpro.smsmaster.data.SmsStore
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** A saved or applied message filter (spec 5). Amounts are in paise. AND across fields. */
data class MsgFilter(
    var keyword: String = "", var sender: String = "",
    /** "" | today | yesterday | week | month | custom */
    var preset: String = "", var from: Long = 0, var to: Long = 0,
    /** a [Tag] name, or "" for any */
    var tag: String = "", var min: Long = 0, var max: Long = 0,
    /** SIM subscription id, -1 = any */
    var sim: Int = -1,
    /** "" | unread | starred */
    var status: String = ""
) {
    fun count(): Int = listOf(keyword.isNotBlank(), sender.isNotBlank(), preset.isNotEmpty(), tag.isNotEmpty(),
        min > 0, max > 0, sim >= 0, status.isNotEmpty()).count { it }

    /** Date range in local calendar days, start and end inclusive. */
    fun range(now: Long = System.currentTimeMillis()): Pair<Long, Long> {
        fun day(offset: Int): Calendar = Calendar.getInstance().apply {
            timeInMillis = now; add(Calendar.DAY_OF_YEAR, offset)
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val endToday = day(1).timeInMillis - 1
        return when (preset) {
            "today" -> day(0).timeInMillis to endToday
            "yesterday" -> day(-1).timeInMillis to day(0).timeInMillis - 1
            "week" -> day(-6).timeInMillis to endToday
            "month" -> day(0).apply { set(Calendar.DAY_OF_MONTH, 1) }.timeInMillis to endToday
            "custom" -> from to to
            else -> 0L to 0L
        }
    }

    fun json(): JSONObject = JSONObject().put("keyword", keyword).put("sender", sender).put("preset", preset).put("from", from).put("to", to)
        .put("tag", tag).put("min", min).put("max", max).put("sim", sim).put("status", status)

    companion object {
        fun of(o: JSONObject) = MsgFilter(o.optString("keyword"), o.optString("sender"), o.optString("preset"), o.optLong("from"), o.optLong("to"),
            o.optString("tag"), o.optLong("min"), o.optLong("max"), o.optInt("sim", -1), o.optString("status"))
    }
}

/** Smart Folders: named filters kept on the phone. A folder is a saved query, never a copy of messages. */
object SmartFolders {
    data class Folder(val name: String, val filter: MsgFilter)

    fun all(a: MainActivity): List<Folder> = try {
        val arr = JSONArray(a.prefs.smartFolders)
        (0 until arr.length()).map { val o = arr.getJSONObject(it); Folder(o.getString("name"), MsgFilter.of(o.getJSONObject("filter"))) }
    } catch (_: Exception) { emptyList() }

    fun save(a: MainActivity, list: List<Folder>) {
        val arr = JSONArray(); for (f in list) arr.put(JSONObject().put("name", f.name).put("filter", f.filter.json()))
        a.prefs.smartFolders = arr.toString()
    }

    fun add(a: MainActivity, name: String, f: MsgFilter) = save(a, all(a).filter { it.name != name } + Folder(name, f.copy()))
    fun remove(a: MainActivity, name: String) = save(a, all(a).filter { it.name != name })
}

/** Runs a filter over the phone's SMS. */
object FilterRun {
    data class Hit(val m: Msg, val name: String, val tag: Tag?, val amount: Long?)

    fun run(a: MainActivity, f: MsgFilter, limit: Int = 500): List<Hit> {
        val (from, to) = f.range()
        val store = SmsStore(a)
        val rows = store.filtered(f.keyword, f.sender, from, to, f.sim, f.status == "unread")
        val db = Db.get(a)
        val starredMsgs = if (f.status == "starred") db.pinnedMessageIds() else emptySet<Long>()
        val starredKeys = if (f.status == "starred") db.allSenders().filterValues { it.pinned }.keys else emptySet<String>()
        val want = Tag.of(f.tag)
        val out = ArrayList<Hit>()
        for (m in rows) {
            if (f.status == "starred" && m.id !in starredMsgs && Sender.key(m.address) !in starredKeys) continue
            val sem = if (want != null || f.min > 0 || f.max > 0 || true) Semantic.of(m.address, m.body, m.date) else null
            if (want != null && sem?.tag != want) continue
            val amt = sem?.amount ?: Rupees.all(m.body).firstOrNull()?.second
            if (f.min > 0 && (amt == null || amt < f.min)) continue
            if (f.max > 0 && (amt == null || amt > f.max)) continue
            val name = Contacts.nameFor(a, m.address) ?: Sender.displayName(m.address)
            out.add(Hit(m, name, sem?.tag, sem?.amount))
            if (out.size >= limit) break
        }
        return out
    }
}

/** The filter sheet as a full page: keyword, sender, dates, type, amount, SIM and status. */
class FilterScreen(a: MainActivity, start: MsgFilter = MsgFilter(), private val onApply: ((MsgFilter) -> Unit)? = null) : Screen(a) {
    override val usesKeyboard = true
    private val f = start.copy()
    private lateinit var body: LinearLayout

    override fun build(): View {
        val root = ui.col()
        root.addView(a.header("Filter messages", true,
            ui.text("Reset", 14, 700, p.accent).apply {
                setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12)); background = ui.ripple(null, 12); isClickable = true
                setOnClickListener { f.keyword = ""; f.sender = ""; f.preset = ""; f.from = 0; f.to = 0; f.tag = ""; f.min = 0; f.max = 0; f.sim = -1; f.status = ""; render() }
            }))
        val sv = ScrollView(a).apply { isFillViewport = true }
        body = ui.col(10, 16, 8)
        sv.addView(body)
        root.addView(sv, ui.lp(ui.match(), 0, 1f))
        val actions = ui.row(10, 16, 10)
        actions.addView(ui.outlineButton("Save as Smart Folder", 50) { saveFolder() }, ui.lp(0, ui.wrap(), 1f))
        actions.addView(ui.primaryButton("Apply filters", 50) { apply() }, ui.lp(0, ui.wrap(), 1f))
        root.addView(actions)
        render()
        return root
    }

    private fun field(hint: String, value: String, number: Boolean = false, onChange: (String) -> Unit): EditText = EditText(a).apply {
        setText(value); this.hint = hint
        setTextColor(p.text); setHintTextColor(p.muted); textSize = 15f
        background = ui.rounded(p.surface, 14, p.line, 1); setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
        setSingleLine()
        if (number) inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { onChange(s?.toString() ?: "") }
        })
    }

    private fun label(s: String) = ui.text(s, 13, 700, p.muted).apply { setPadding(ui.dp(2), ui.dp(8), 0, 0) }

    private fun chipRow(opts: List<Pair<String, String>>, sel: String, pick: (String) -> Unit): View {
        val r = ui.row(8)
        for ((k, l) in opts) r.addView(ui.chip(l, k == sel) { pick(k); render() })
        return HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; addView(r) }
    }

    private fun render() {
        body.removeAllViews()
        body.addView(label("Keyword, amount or account"))
        body.addView(field("e.g. UPI, 2450, XX4821", f.keyword) { f.keyword = it })
        body.addView(label("Contact or sender"))
        body.addView(field("Name, number or sender ID such as HDFCBK", f.sender) { f.sender = it })

        body.addView(label("Date"))
        body.addView(chipRow(listOf("" to "Any time", "today" to "Today", "yesterday" to "Yesterday", "week" to "Last 7 days", "month" to "This month", "custom" to "Pick dates"), f.preset) {
            f.preset = it
            if (it == "custom" && f.from == 0L) { val (s, e) = MsgFilter(preset = "week").range(); f.from = s; f.to = e }
        })
        if (f.preset == "custom") {
            val r = ui.row(10)
            r.addView(ui.outlineButton("From  " + Fmt.day(f.from), 46) { pickDate(true) }, ui.lp(0, ui.wrap(), 1f))
            r.addView(ui.outlineButton("To  " + Fmt.day(f.to), 46) { pickDate(false) }, ui.lp(0, ui.wrap(), 1f))
            body.addView(r)
            body.addView(ui.text("For one day, pick the same date twice.", 12, 500, p.muted))
        }

        body.addView(label("Message type"))
        body.addView(chipRow(listOf("" to "All types") + Tag.values().map { it.name to it.label }, f.tag) { f.tag = it })

        body.addView(label("Amount (₹)"))
        val amt = ui.row(10)
        amt.addView(field("Min", if (f.min > 0) (f.min / 100).toString() else "", true) { f.min = (it.toDoubleOrNull()?.times(100))?.toLong() ?: 0 }, ui.lp(0, ui.wrap(), 1f))
        amt.addView(field("Max", if (f.max > 0) (f.max / 100).toString() else "", true) { f.max = (it.toDoubleOrNull()?.times(100))?.toLong() ?: 0 }, ui.lp(0, ui.wrap(), 1f))
        body.addView(amt)

        val sims = try { Sims.active(a) } catch (_: Exception) { emptyList() }
        if (sims.size > 1) {
            body.addView(label("SIM"))
            body.addView(chipRow(listOf("-1" to "Any SIM") + sims.map { it.subId.toString() to "SIM ${it.slot + 1}" }, f.sim.toString()) { f.sim = it.toInt() })
        }
        body.addView(label("Status"))
        body.addView(chipRow(listOf("" to "Any", "unread" to "Unread", "starred" to "Starred"), f.status) { f.status = it })
        body.addView(ui.space(12))
    }

    private fun pickDate(isFrom: Boolean) {
        val c = Calendar.getInstance().apply { timeInMillis = if (isFrom) f.from else f.to }
        DatePickerDialog(a, { _, y, m, d ->
            val cal = Calendar.getInstance().apply { set(y, m, d, 0, 0, 0); set(Calendar.MILLISECOND, 0) }
            if (isFrom) f.from = cal.timeInMillis else f.to = cal.timeInMillis + 86_400_000L - 1
            render()
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun valid(): Boolean {
        if (f.preset == "custom" && f.from > f.to) { a.info("Check the dates", "The start date is after the end date."); return false }
        if (f.min > 0 && f.max > 0 && f.min > f.max) { a.info("Check the amounts", "The minimum is more than the maximum."); return false }
        return true
    }

    private fun apply() {
        if (!valid()) return
        a.hideKeyboard()
        a.pop()
        if (onApply != null) onApply.invoke(f.copy()) else a.push(ResultsScreen(a, f.copy(), null))
    }

    private fun saveFolder() {
        if (!valid()) return
        if (f.count() == 0) { a.info("Nothing to save", "Choose at least one filter first."); return }
        a.ask("Save Smart Folder", "It updates by itself as new messages arrive.", "Folder name, e.g. HDFC debits") { name ->
            val n = name.trim()
            if (n.isEmpty()) return@ask
            SmartFolders.add(a, n, f)
            a.toast("Smart Folder saved")
            a.pop(); a.push(ResultsScreen(a, f.copy(), n))
        }
    }
}

/** Filter results: one row per message, newest first. Tap opens the sender's conversation. */
class ResultsScreen(a: MainActivity, private var f: MsgFilter, private val folder: String?) : Screen(a) {
    private var hits: List<FilterRun.Hit> = emptyList()
    private lateinit var info: TextView
    private val adapter = Adapter()
    private var loading = true

    override fun build(): View {
        val root = ui.col()
        root.addView(a.header(folder ?: "Filtered messages", true,
            ui.iconButton(R.drawable.ic_search, "Edit filters") { a.push(FilterScreen(a, f) { nf -> f = nf; onShow() }) }))
        info = ui.text("", 13, 600, p.muted).apply { setPadding(ui.dp(20), ui.dp(4), ui.dp(20), ui.dp(8)) }
        root.addView(info)
        val list = ListView(a).apply {
            divider = null; dividerHeight = 0; selector = android.graphics.drawable.ColorDrawable(0)
            adapter = this@ResultsScreen.adapter; clipToPadding = false; setPadding(0, 0, 0, ui.dp(24))
        }
        root.addView(list, ui.lp(ui.match(), 0, 1f))
        return root
    }

    override fun onShow() {
        loading = true; paintInfo()
        Bg.run {
            val h = try { FilterRun.run(a, f) } catch (e: Exception) { android.util.Log.e("SMSM", "filter", e); emptyList() }
            Bg.ui { hits = h; loading = false; adapter.notifyDataSetChanged(); paintInfo() }
        }
    }

    private fun paintInfo() {
        val n = f.count()
        info.text = when {
            loading -> "Searching…"
            hits.isEmpty() -> "No matching messages. Change the filters or try another category."
            else -> "${hits.size}${if (hits.size >= 500) "+" else ""} messages · $n ${if (n == 1) "filter" else "filters"}"
        }
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = hits.size
        override fun getItem(position: Int) = hits[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View = rowView(hits[position])
    }

    private fun rowView(h: FilterRun.Hit): View {
        val pad = p.rowPad
        val row = ui.row(12, 16, pad, false)
        row.layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        row.background = ui.ripple(null)
        row.addView(ui.avatar(ui.initials(h.name), ui.colorFor(Sender.key(h.m.address)), if (p.compact) 34 else 42))
        val c = ui.col(if (p.compact) 2 else 4)
        val top = ui.row(6)
        top.addView(ui.text(h.name, 15, if (h.m.read) 700 else 800, p.text, 1), ui.lp(0, ui.wrap(), 1f))
        top.addView(ui.text(Fmt.short(a, h.m.date), 12, 500, p.muted))
        c.addView(top)
        if (h.tag != null) c.addView(ui.tagLine(h.tag, h.amount))
        val body = h.m.body.let { b -> CodeDetector.detect(b)?.let { b.replace(it.code, CodeDetector.masked(it.code)) } ?: b }
        c.addView(ui.text(body, p.msgSize - 1, 400, p.muted, if (p.compact) 1 else if (p.spacious) 3 else 2))
        row.addView(c, ui.lp(0, ui.wrap(), 1f))
        row.isClickable = true
        row.setOnClickListener { a.push(ThreadScreen(a, h.m.threadId)) }
        return row
    }
}

/** Settings > Smart Folders: open, delete or make one. */
class SmartFoldersScreen(a: MainActivity) : Screen(a) {
    private lateinit var body: LinearLayout
    override fun build(): View {
        val (root, b) = a.page(a.header("Smart Folders", true))
        body = b
        return root
    }
    override fun onShow() {
        body.removeAllViews()
        body.addView(ui.text("Saved searches update by themselves as new messages arrive. Nothing is moved or copied.", 13, 500, p.muted).apply { setPadding(ui.dp(4), 0, ui.dp(4), ui.dp(6)) })
        val list = SmartFolders.all(a)
        if (list.isNotEmpty()) {
            val card = ui.card(20, 0)
            for ((i, f) in list.withIndex()) {
                if (i > 0) card.addView(ui.divider())
                card.addView(ui.listRow(f.name, "${f.filter.count()} ${if (f.filter.count() == 1) "filter" else "filters"}", R.drawable.ic_folder, p.accent,
                    ui.iconButton(R.drawable.ic_trash, "Delete ${f.name}", p.muted) {
                        a.confirm("Delete \"${f.name}\"?", "Only the saved search goes. No messages are deleted.", "Delete") { SmartFolders.remove(a, f.name); onShow() }
                    }) { a.push(ResultsScreen(a, f.filter.copy(), f.name)) })
            }
            body.addView(card)
        }
        body.addView(ui.primaryButton("Create from filters") { a.push(FilterScreen(a)) })
    }
}

@Suppress("unused") private fun keepImports(g: Int = Gravity.CENTER) = Unit
