package `in`.acmpro.smsmaster.screens

import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.Screen
import `in`.acmpro.smsmaster.core.Sender
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Contacts
import `in`.acmpro.smsmaster.data.Msg
import `in`.acmpro.smsmaster.data.Sims
import `in`.acmpro.smsmaster.data.SmsStore
import `in`.acmpro.smsmaster.msg.Sending

/** New message: pick a person or type a number, then write. */
class ComposeScreen(a: MainActivity, private val to: String? = null, private val body: String? = null) : Screen(a) {
    override val usesKeyboard = true
    private lateinit var toField: EditText
    private lateinit var msgField: EditText
    private lateinit var list: ListView
    private var results: List<Contacts.Entry> = emptyList()
    private var picked: Contacts.Entry? = null
    private val adapter = Adapter()
    private val searchTask = Runnable { search() }

    override fun build(): View {
        val root = ui.col()
        root.addView(a.header("New message", true))
        val toRow = ui.row(8, 16, 6)
        toRow.addView(ui.text("To", 14, 700, p.muted))
        toField = EditText(a).apply {
            hint = "Name or number"; setTextColor(p.text); setHintTextColor(p.muted); textSize = 16f
            background = null; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME
            setText(to ?: "")
        }
        toRow.addView(toField, ui.lp(0, ui.wrap(), 1f))
        root.addView(toRow)
        root.addView(View(a).apply { setBackgroundColor(p.line) }, ui.lp(ui.match(), 1))
        list = ListView(a).apply {
            divider = null; adapter = this@ComposeScreen.adapter
            setOnItemClickListener { _, _, pos, _ -> results.getOrNull(pos)?.let { pick(it) } }
        }
        root.addView(list, ui.lp(ui.match(), 0, 1f))
        val composer = ui.row(8, 10, 8)
        composer.setBackgroundColor(p.surface)
        msgField = EditText(a).apply {
            hint = "Text message"; setTextColor(p.text); setHintTextColor(p.muted); textSize = 15f
            background = ui.rounded(p.surface2, 22); setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10)); maxLines = 5
            inputType = EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE or EditorInfo.TYPE_TEXT_FLAG_CAP_SENTENCES
            setText(body ?: "")
        }
        composer.addView(msgField, ui.lp(0, ui.wrap(), 1f))
        composer.addView(FrameLayout(a).apply {
            background = ui.ripple(ui.rounded(p.accent, 22), 22); contentDescription = "Send"; isClickable = true
            addView(ui.icon(R.drawable.ic_send, android.graphics.Color.WHITE, 20).apply { layoutParams = FrameLayout.LayoutParams(ui.dp(20), ui.dp(20), Gravity.CENTER) })
            setOnClickListener { send() }
        }, LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)))
        root.addView(composer)
        toField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { picked = null; Bg.cancel(searchTask); Bg.uiDelayed(200, searchTask) }
        })
        return root
    }

    override fun onShow() { if (to.isNullOrBlank()) a.showKeyboard(toField) else a.showKeyboard(msgField); search() }

    private fun search() {
        val q = toField.text.toString().trim()
        Bg.run {
            val r = if (Contacts.can(a)) Contacts.search(a, q) else emptyList()
            Bg.ui { results = r; adapter.notifyDataSetChanged() }
        }
    }

    private fun pick(e: Contacts.Entry) {
        picked = e
        toField.setText(e.name + " <" + e.number + ">")
        toField.setSelection(toField.text.length)
        picked = e
        results = emptyList(); adapter.notifyDataSetChanged()
        a.showKeyboard(msgField)
    }

    private fun recipient(): String? {
        picked?.let { return it.number }
        val raw = toField.text.toString().trim()
        val inBrackets = Regex("<([^>]+)>").find(raw)?.groupValues?.get(1)
        val cand = (inBrackets ?: raw).replace(Regex("[\\s()-]"), "")
        return if (cand.matches(Regex("^\\+?[0-9]{3,15}$"))) cand else null
    }

    private fun send() {
        val text = msgField.text.toString()
        val r = recipient()
        if (r == null) { a.toast("Pick a contact or type a phone number"); return }
        if (text.isBlank()) { a.toast("Write a message first"); return }
        if (!a.isDefaultSms()) { a.toast("Make SMS Master your SMS app to send"); return }
        Bg.run {
            val thread = Sending.send(a, r, text, Sims.defaultSms())
            Bg.ui { a.pop(); if (thread > 0) a.push(ThreadScreen(a, thread, addressHint = r)) }
        }
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = results.size
        override fun getItem(position: Int) = results[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val e = results[position]
            val r = ui.row(12, 16, 10)
            r.layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            r.addView(ui.avatar(ui.initials(e.name), ui.colorFor(e.number), 40))
            val c = ui.col(2)
            c.addView(ui.text(e.name, 15, 700, p.text, 1)); c.addView(ui.text(e.number, 13, 400, p.muted, 1))
            r.addView(c, ui.lp(0, ui.wrap(), 1f))
            return r
        }
    }
}

/** Search across all messages on the phone. */
class SearchScreen(a: MainActivity) : Screen(a) {
    override val usesKeyboard = true
    private lateinit var field: EditText
    private lateinit var info: TextView
    private var results: List<Msg> = emptyList()
    private val adapter = Adapter()
    private val task = Runnable { run() }

    override fun build(): View {
        val root = ui.col()
        val head = ui.row(4, 4, 6)
        head.addView(ui.iconButton(R.drawable.ic_back, "Back") { a.pop() })
        field = EditText(a).apply {
            hint = "Sender, amount or word"; setTextColor(p.text); setHintTextColor(p.muted); textSize = 16f
            background = ui.rounded(p.surface, 16); setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10))
            setSingleLine(); imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        head.addView(field, ui.lp(0, ui.wrap(), 1f).apply { rightMargin = ui.dp(12) })
        root.addView(head)
        info = ui.text("Type at least 2 letters.", 13, 500, p.muted).apply { setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(8)) }
        root.addView(info)
        val list = ListView(a).apply {
            divider = null; adapter = this@SearchScreen.adapter
            setOnItemClickListener { _, _, pos, _ -> results.getOrNull(pos)?.let { m -> a.push(ThreadScreen(a, m.threadId)) } }
        }
        root.addView(list, ui.lp(ui.match(), 0, 1f))
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { Bg.cancel(task); Bg.uiDelayed(300, task) }
        })
        return root
    }

    override fun onShow() { if (results.isEmpty()) a.showKeyboard(field) }

    private fun run() {
        val q = field.text.toString().trim()
        if (q.length < 2) { results = emptyList(); adapter.notifyDataSetChanged(); info.text = "Type at least 2 letters."; return }
        Bg.run {
            val r = SmsStore(a).searchSmart(q)
            Bg.ui { results = r; adapter.notifyDataSetChanged(); info.text = if (r.isEmpty()) "No messages match \"$q\"." else "${r.size}${if (r.size >= 200) "+" else ""} messages" }
        }
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = results.size
        override fun getItem(position: Int) = results[position]
        override fun getItemId(position: Int) = results[position].id
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val m = results[position]
            val c = ui.col(3, 20, 10)
            c.layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            val top = ui.row(8)
            top.addView(ui.text(Contacts.nameFor(a, m.address) ?: Sender.displayName(m.address), 14, 700, p.text, 1), ui.lp(0, ui.wrap(), 1f))
            top.addView(ui.text(Fmt.short(a, m.date), 12, 500, p.muted))
            c.addView(top)
            c.addView(ui.text(m.body, 13, 400, p.muted, 3))
            return c
        }
    }
}
