package `in`.acmpro.smsmaster.screens

import android.content.Intent
import android.net.Uri
import android.text.Editable
import android.text.TextWatcher
import android.text.util.Linkify
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import `in`.acmpro.smsmaster.MainActivity
import `in`.acmpro.smsmaster.R
import `in`.acmpro.smsmaster.Screen
import `in`.acmpro.smsmaster.core.Bucket
import `in`.acmpro.smsmaster.core.CodeDetector
import `in`.acmpro.smsmaster.core.Semantic
import `in`.acmpro.smsmaster.core.Tag
import `in`.acmpro.smsmaster.core.Sender
import `in`.acmpro.smsmaster.core.SpamCheck
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Changes
import `in`.acmpro.smsmaster.data.Contacts
import `in`.acmpro.smsmaster.core.LinkCheck
import `in`.acmpro.smsmaster.data.Db
import `in`.acmpro.smsmaster.data.Msg
import `in`.acmpro.smsmaster.data.Sims
import `in`.acmpro.smsmaster.data.SmsStore
import `in`.acmpro.smsmaster.msg.Clip
import `in`.acmpro.smsmaster.msg.Notifier
import `in`.acmpro.smsmaster.msg.Sending
import `in`.acmpro.smsmaster.msg.canReplyTo

class ThreadScreen(a: MainActivity, val threadId: Long, private val draft: String? = null, private val addressHint: String? = null) : Screen(a) {
    private var addresses: List<String> = addressHint?.let { listOf(it) } ?: emptyList()
    private var msgs: List<Msg> = emptyList()
    private val items = ArrayList<Any>()
    private lateinit var list: ListView
    private lateinit var title: android.widget.TextView
    private lateinit var sub: android.widget.TextView
    private lateinit var pinBtn: FrameLayout
    private lateinit var composer: LinearLayout
    private lateinit var input: EditText
    private lateinit var simChip: android.widget.TextView
    private lateinit var noReply: android.widget.TextView
    private val adapter = Adapter()
    private var sims: List<Sims.Sim> = emptyList()
    private var subId = -1
    private var name = addressHint ?: ""
    private var pinned = false
    private var bucket: Bucket = Bucket.PEOPLE
    private var spam = false
    private var spamOk = false
    private var spamHint: String? = null
    private var pinnedIds: Set<Long> = emptySet()
    private lateinit var spamBar: LinearLayout

    override val usesKeyboard = true

    private var contact = false
    private val risky = HashMap<Long, LinkCheck.Result>()
    private val NONE = LinkCheck.Result("", "", "", LinkCheck.Level.OK, emptyList())
    private val key: String get() = if (addresses.size > 1) "group:$threadId" else Sender.key(addresses.firstOrNull() ?: "")
    private val address: String get() = addresses.firstOrNull() ?: ""

    override fun build(): View {
        val root = ui.col()
        val head = ui.row(4, 4, 6)
        head.minimumHeight = ui.dp(60)
        head.addView(ui.iconButton(R.drawable.ic_back, "Back") { a.pop() })
        val titles = ui.col(1)
        title = ui.text(name, 17, 800, p.text, 1)
        sub = ui.text("", 12, 500, p.muted, 1)
        titles.addView(title); titles.addView(sub)
        head.addView(titles, ui.lp(0, ui.wrap(), 1f))
        pinBtn = ui.iconButton(R.drawable.ic_pin, "Star") { togglePin() }
        head.addView(pinBtn)
        head.addView(ui.iconButton(R.drawable.ic_more, "More options") { menu() })
        root.addView(head)
        root.addView(ui.fadeLine(0))
        spamBar = ui.card(0, 14, p.redSoft).apply { visibility = View.GONE }
        root.addView(spamBar)

        list = ListView(a).apply {
            divider = null; dividerHeight = 0
            selector = android.graphics.drawable.ColorDrawable(0)
            isStackFromBottom = true
            transcriptMode = AbsListView.TRANSCRIPT_MODE_NORMAL
            clipToPadding = false
            setPadding(0, ui.dp(8), 0, ui.dp(8))
            adapter = this@ThreadScreen.adapter
        }
        root.addView(list, ui.lp(ui.match(), 0, 1f))

        composer = ui.row(8, 10, 8)
        composer.setBackgroundColor(p.surface)
        simChip = ui.pill("SIM 1", p.accentSoft, p.accent, 12).apply {
            visibility = View.GONE; isClickable = true; minHeight = ui.dp(36); gravity = Gravity.CENTER
            setOnClickListener { pickSim() }
        }
        composer.addView(simChip)
        input = EditText(a).apply {
            hint = "Text message"
            setTextColor(p.text); setHintTextColor(p.muted)
            textSize = 15f
            background = ui.rounded(p.surface2, 22)
            setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10))
            maxLines = 5
            inputType = EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE or EditorInfo.TYPE_TEXT_FLAG_CAP_SENTENCES
            if (draft != null) setText(draft)
        }
        composer.addView(input, ui.lp(0, ui.wrap(), 1f))
        val send = FrameLayout(a).apply {
            background = ui.ripple(ui.rounded(p.accent, 22), 22)
            contentDescription = "Send"
            isClickable = true; isFocusable = true
            addView(ui.icon(R.drawable.ic_send, p.onAccent, 20).apply { layoutParams = FrameLayout.LayoutParams(ui.dp(20), ui.dp(20), Gravity.CENTER) })
            setOnClickListener { send() }
        }
        composer.addView(send, LinearLayout.LayoutParams(ui.dp(44), ui.dp(44)))
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { send.alpha = if (s.isNullOrBlank()) 0.5f else 1f }
        })
        send.alpha = if (draft.isNullOrBlank()) 0.5f else 1f
        root.addView(composer)
        noReply = ui.text("This sender doesn't take replies", 13, 600, p.muted).apply {
            gravity = Gravity.CENTER; setPadding(0, ui.dp(14), 0, ui.dp(14)); setBackgroundColor(p.surface); visibility = View.GONE
        }
        root.addView(noReply)
        return root
    }

    override fun onShow() { load() }

    private fun load() {
        Bg.run {
            val store = SmsStore(a)
            val m = store.messages(threadId, 400)
            if (addresses.isEmpty()) {
                addresses = store.conversations().firstOrNull { it.threadId == threadId }?.addresses
                    ?: m.firstOrNull { it.address.isNotBlank() }?.let { listOf(it.address) } ?: emptyList()
            }
            val s = Db.get(a).sender(key)
            val nm = if (addresses.size > 1) addresses.joinToString(", ") { Contacts.nameFor(a, it)?.substringBefore(' ') ?: Sender.displayName(it) }
                     else Contacts.nameFor(a, address) ?: Sender.displayName(address)
            val db = Db.get(a)
            val single = addresses.size == 1
            val isContact = single && Contacts.nameFor(a, address) != null
            val bankish = db.moneySenderKinds()[key]?.isNotEmpty() == true
            val otp = db.otpSenderKeys().contains(key)
            val lastBody = m.lastOrNull { it.incoming }?.body ?: ""
            val hint = if (!single || s?.spam == true || s?.spamOk == true || s?.pinned == true) null
                       else SpamCheck.reason(address, lastBody, isContact, bankish, otp)
            val pins = db.pinnedMessageIds()
            val simList = Sims.active(a)
            val lastOut = m.lastOrNull { !it.incoming && it.subId >= 0 }?.subId
            val lastIn = m.lastOrNull { it.incoming && it.subId >= 0 }?.subId
            if (m.any { !it.read && it.incoming }) { store.markThreadRead(threadId); Notifier.clearThread(a, threadId); Changes.fire() }
            Bg.ui {
                if (contact != isContact) risky.clear()
                contact = isContact
                msgs = m; name = nm; spam = s?.spam == true; spamOk = s?.spamOk == true; spamHint = hint; pinnedIds = pins; pinned = s?.pinned == true; bucket = s?.bucket ?: if (Sender.isBusiness(address)) Bucket.UPDATES else Bucket.PEOPLE
                sims = simList
                if (subId < 0) subId = lastOut ?: lastIn ?: Sims.defaultSms()
                render()
            }
        }
    }

    private fun render() {
        title.text = name
        val simLabel = Sims.label(a, subId, sims)
        sub.text = listOfNotNull(if (addresses.size == 1 && name != address && !Sender.isBusiness(address)) address else null, "${msgs.size} ${if (msgs.size == 1) "message" else "messages"}", Look.bucketLabel(bucket)).joinToString(" · ")
        (pinBtn.getChildAt(0) as ImageView).setColorFilter(if (pinned) p.accent else p.muted)
        pinBtn.contentDescription = if (pinned) "Unstar" else "Star"
        val replies = canReplyTo(address, addresses.size > 1) && a.isDefaultSms()
        composer.visibility = if (replies) View.VISIBLE else View.GONE
        noReply.visibility = if (replies) View.GONE else View.VISIBLE
        noReply.text = when {
            !a.isDefaultSms() -> "Make SMS Master your SMS app to reply"
            addresses.size > 1 -> "Group replies come in a later version"
            else -> "This sender doesn't take replies"
        }
        simChip.visibility = if (simLabel != null) View.VISIBLE else View.GONE
        simChip.text = simLabel ?: ""
        input.hint = if (simLabel != null) "Text message · $simLabel" else "Text message"
        paintSpamBar()
        items.clear()
        var last = 0L
        for (m in msgs) {
            if (last == 0L || !Fmt.sameDay(last, m.date)) items.add(Fmt.day(m.date))
            items.add(m); last = m.date
        }
        adapter.notifyDataSetChanged()
    }

    private fun paintSpamBar() {
        spamBar.removeAllViews()
        val show = addresses.size == 1 && (spam || spamHint != null)
        spamBar.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) return
        spamBar.addView(ui.text(if (spam) "In Spam" else "This looks like spam", 14, 800, p.red))
        spamBar.addView(ui.text(if (spam) "You flagged this sender. Their messages stay out of your inbox."
            else "${spamHint ?: ""}. Nothing is moved until you decide.", 13, 500, p.text, 3).apply { setPadding(0, ui.dp(3), 0, ui.dp(8)) })
        val btns = ui.row(8)
        if (spam) {
            btns.addView(ui.softButton("Not spam") { Bg.run { Db.get(a).setSpam(key, false); Changes.fire() }; spam = false; spamOk = true; render() })
        } else {
            btns.addView(ui.softButton("Mark as spam") { Inbox.flagSpam(a, key, name); spam = true; spamHint = null; render() })
            btns.addView(ui.softButton("Not spam") { Bg.run { Db.get(a).setNotSpam(key); Changes.fire() }; spamHint = null; spamOk = true; render() })
        }
        spamBar.addView(btns)
    }

    private fun pickSim() {
        if (sims.size < 2) return
        a.choose("Send with", sims.map { "SIM ${it.slot} · ${it.name}" }) { subId = sims[it].subId; render() }
    }

    private fun send() {
        val text = input.text.toString()
        if (text.isBlank() || address.isBlank()) return
        input.setText("")
        val to = address; val sid = subId
        Bg.run { Sending.send(a, to, text, sid); Bg.ui { load() } }
    }

    private fun togglePin() {
        val now = !pinned
        Bg.run { Db.get(a).setPinned(key, now); Changes.fire() }
        pinned = now; render()
        a.toast(if (now) "Starred. It stays at the top of your inbox." else "Unstarred")
    }

    private fun menu() {
        val opts = ArrayList<Pair<String, () -> Unit>>()
        opts.add("Correct category…" to { Inbox.moveTo(a, key, name) })
        opts.add("Archive" to { Bg.run { Db.get(a).setArchived(key, true); Changes.fire() }; a.toast("Archived. Find it under Archived in the inbox."); a.pop() })
        if (addresses.size == 1 && !Sender.isBusiness(address)) {
            opts.add("Call" to { a.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", address, null))) })
            opts.add("Copy number" to { Clip.copyPlain(a, address); a.toast("Number copied") })
        }
        if (addresses.size == 1) {
            if (spam) opts.add("Not spam" to { Bg.run { Db.get(a).setSpam(key, false); Changes.fire() }; spam = false; spamOk = true; render() })
            else opts.add("Mark as spam" to { Inbox.flagSpam(a, key, name); spam = true; spamHint = null; render() })
            opts.add("Block sender" to { Inbox.block(a, key, name) })
        }
        opts.add("Delete conversation" to {
            a.confirm("Delete this conversation?", "All messages with $name will be removed from this phone.", "Delete") {
                Bg.run { SmsStore(a).deleteThread(threadId); Changes.fire(); Bg.ui { a.pop() } }
            }
        })
        a.choose(null, opts.map { it.first }) { opts[it].second() }
    }

    private fun messageMenu(m: Msg) {
        val opts = ArrayList<Pair<String, () -> Unit>>()
        CodeDetector.detect(m.body)?.let { c -> opts.add("Copy OTP" to { Clip.copy(a, c.code); if (android.os.Build.VERSION.SDK_INT < 33) a.toast("OTP copied") }) }
        if (m.body.isNotBlank()) opts.add("Copy text" to { Clip.copyPlain(a, m.body); a.toast("Copied") })
        if (!m.mms && m.body.isNotBlank()) {
            val on = pinnedIds.contains(m.id)
            opts.add((if (on) "Unstar message" else "Star message") to {
                val pm = Db.PinnedMsg(m.id, threadId, m.address.ifBlank { address }, m.body, m.date)
                Bg.run { Db.get(a).pinMessage(pm, !on); Changes.fire(); val ids = Db.get(a).pinnedMessageIds(); Bg.ui { pinnedIds = ids; render() } }
                a.toast(if (on) "Message unstarred" else "Starred. Find it under Starred in your inbox.")
            })
        }
        if (m.body.isNotBlank()) opts.add("Forward" to { a.push(ComposeScreen(a, null, m.body)) })
        if (m.failed && !m.mms) opts.add("Try again" to { Bg.run { Sending.retry(a, m.id, m.address.ifBlank { address }, m.body, m.subId); Bg.ui { load() } } })
        opts.add("Delete message" to { Bg.run { SmsStore(a).deleteMessage(m); Changes.fire(); Bg.ui { load() } } })
        a.choose(null, opts.map { it.first }) { opts[it].second() }
    }

    private val sems = HashMap<Long, Semantic.Result>()
    private val NOSEM = Semantic.Result(Tag.OFFER, null)
    private var bodyHolder: LinearLayout? = null

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (items[position] is String) 0 else 1
        override fun isEnabled(position: Int) = false

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val it = items[position]
            if (it is String) {
                return ui.dayLabel(it).apply {
                    layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                }
            }
            val m = it as Msg
            val out = !m.incoming
            val wrap = ui.col(3, 12, 3)
            wrap.gravity = if (out) Gravity.END else Gravity.START
            wrap.layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            val maxW = (a.resources.displayMetrics.widthPixels * 0.78).toInt()
            for (img in m.images) {
                val iv = ImageView(a).apply {
                    adjustViewBounds = true; maxWidth = maxW; maxHeight = ui.dp(320)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    background = ui.rounded(p.surface2, 16); clipToOutline = true
                    contentDescription = "Picture"
                    setOnClickListener { _ -> try { a.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(img, "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } catch (_: Exception) {} }
                }
                Images.load(a, img, iv, 900)
                wrap.addView(iv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            if (m.body.isNotBlank() || m.images.isEmpty()) {
                val b = ui.text(m.body.ifBlank { "Picture message" }, p.msgSize + 1, 400, if (out) p.onAccent else p.text)
                b.maxWidth = maxW
                b.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10))
                b.background = if (out) ui.corners(if (m.failed) p.red else p.accent, 18, 18, 6, 18) else ui.corners(p.surface, 18, 18, 18, 6)
                // Transaction, bill, OTP and offer messages get a tag and a tinted card (spec 6); the original text stays below.
                val sem = if (m.incoming && !m.mms) sems.getOrPut(m.id) { Semantic.of(m.address.ifBlank { address }, m.body, m.date) ?: NOSEM } .takeIf { it !== NOSEM } else null
                if (sem != null) {
                    b.background = null
                    b.setPadding(ui.dp(14), ui.dp(4), ui.dp(14), ui.dp(12))
                    val card = ui.col(0)
                    card.background = ui.rounded(p.tagSoft(sem.tag), 18)
                    card.addView(ui.tagLine(sem.tag, sem.amount, 20).apply { setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(2)) })
                    if (sem.tag == Tag.BILL) card.addView(ui.text("Shown in Reminders. Not counted as money spent.", 12, 500, p.muted).apply { setPadding(ui.dp(14), ui.dp(4), ui.dp(14), 0) })
                    if (sem.tag == Tag.FAILED) card.addView(ui.text("Failed: not counted as money spent.", 12, 500, p.muted).apply { setPadding(ui.dp(14), ui.dp(4), ui.dp(14), 0) })
                    bodyHolder = card
                }
                b.autoLinkMask = Linkify.WEB_URLS or Linkify.PHONE_NUMBERS or Linkify.EMAIL_ADDRESSES
                b.setLinkTextColor(if (out) p.onAccent else p.accent)
                // Messages you receive get their amounts, OTPs, dates and reference numbers picked out.
                b.text = if (m.body.isBlank()) "Picture message" else if (out) m.body else ui.highlight(m.body, m.date)
                // Web links in messages you receive are checked before they open.
                val from = LinkCheck.From(m.address.ifBlank { address }, contact || addresses.size > 1)
                if (m.incoming) LinkGuard.guard(a, b, m.body, from)
                b.setOnLongClickListener { messageMenu(m); true }
                val holder = bodyHolder
                if (holder != null) {
                    holder.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                    holder.setOnLongClickListener { messageMenu(m); true }
                    wrap.addView(holder, LinearLayout.LayoutParams(maxW, ViewGroup.LayoutParams.WRAP_CONTENT))
                    bodyHolder = null
                } else wrap.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                if (m.incoming) risky.getOrPut(m.id) { LinkGuard.risky(m.body, from) ?: NONE }.takeIf { it !== NONE }?.let { r ->
                    wrap.addView(LinkGuard.strip(a, r), LinearLayout.LayoutParams(maxW, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ui.dp(2) })
                }
            }
            if (m.incoming) CodeDetector.detect(m.body)?.let { c ->
                wrap.addView(ui.softButton("Copy OTP") { Clip.copy(a, c.code); if (android.os.Build.VERSION.SDK_INT < 33) a.toast("OTP copied") }
                    .apply { minHeight = ui.dp(34) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            val meta = StringBuilder(Fmt.clock(a, m.date))
            if (!m.mms && pinnedIds.contains(m.id)) meta.append(" · Starred")
            Sims.label(a, m.subId, sims)?.let { meta.append(" · ").append(it) }
            when {
                m.failed -> meta.append(" · Not sent. Long-press to try again")
                m.pending -> meta.append(" · Sending…")
            }
            wrap.addView(ui.text(meta.toString(), 11, 500, if (m.failed) p.red else p.muted).apply { setPadding(ui.dp(4), 0, ui.dp(4), ui.dp(2)) })
            return wrap
        }
    }
}
