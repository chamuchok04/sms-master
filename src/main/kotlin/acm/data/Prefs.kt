package `in`.acmpro.smsmaster.data

import android.content.Context
import android.content.SharedPreferences

/** App settings. Plain SharedPreferences; nothing here is secret except the wrapped passphrase. */
class Prefs(ctx: Context) {
    private val sp: SharedPreferences = ctx.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** off | notif | popup */
    var codeAlert: String
        get() = sp.getString("code_alert", "notif")!!
        set(v) = sp.edit().putString("code_alert", v).apply()
    var autoCopy: Boolean
        get() = sp.getBoolean("auto_copy", false)
        set(v) = sp.edit().putBoolean("auto_copy", v).apply()
    /** days, 0 = never */
    var autoClearDays: Int
        get() = sp.getInt("auto_clear_days", 3)
        set(v) = sp.edit().putInt("auto_clear_days", v).apply()
    var hidePreviews: Boolean
        get() = sp.getBoolean("hide_previews", false)
        set(v) = sp.edit().putBoolean("hide_previews", v).apply()
    var appLock: Boolean
        get() = sp.getBoolean("app_lock", false)
        set(v) = sp.edit().putBoolean("app_lock", v).apply()
    /** system | light | dark | amoled */
    var theme: String
        get() = sp.getString("theme", "system")!!
        set(v) = sp.edit().putString("theme", v).apply()
    /** Accent: royal | teal | lavender | copper | rose | slate */
    var colorTheme: String
        get() = sp.getString("color_theme", "royal")!!
        set(v) = sp.edit().putString("color_theme", v).apply()
    /** compact | comfortable | spacious */
    var density: String
        get() = sp.getString("density", "comfortable")!!
        set(v) = sp.edit().putString("density", v).apply()
    /** Message text size in sp, 12 to 20. */
    var fontSize: Int
        get() = sp.getInt("font_size", 14)
        set(v) = sp.edit().putInt("font_size", v.coerceIn(12, 20)).apply()

    // OTP privacy (spec 4 and 8)
    var otpMask: Boolean
        get() = sp.getBoolean("otp_mask", true)
        set(v) = sp.edit().putBoolean("otp_mask", v).apply()
    var otpCopyMasked: Boolean
        get() = sp.getBoolean("otp_copy_masked", true)
        set(v) = sp.edit().putBoolean("otp_copy_masked", v).apply()
    /** Seconds before a revealed code is masked again; 0 = never. */
    var otpRemaskSecs: Int
        get() = sp.getInt("otp_remask", 10)
        set(v) = sp.edit().putInt("otp_remask", v).apply()
    var otpMaskOnLeave: Boolean
        get() = sp.getBoolean("otp_mask_leave", true)
        set(v) = sp.edit().putBoolean("otp_mask_leave", v).apply()
    /** Estimated validity in minutes when the SMS doesn't say: 1, 3, 5 or 10. */
    var otpFallbackMins: Int
        get() = sp.getInt("otp_fallback", 5)
        set(v) = sp.edit().putInt("otp_fallback", v).apply()
    var screenProtect: Boolean
        get() = sp.getBoolean("screen_protect", false)
        set(v) = sp.edit().putBoolean("screen_protect", v).apply()
    /** OTP cards the user dismissed (SMS ids). Only the card goes; the message stays. */
    var dismissedOtps: Set<String>
        get() = sp.getStringSet("otp_dismissed", emptySet())!!.toSet()
        set(v) = sp.edit().putStringSet("otp_dismissed", v).apply()

    /** Smart Folders: saved filter queries as JSON (an array of {name, filter}). */
    var smartFolders: String
        get() = sp.getString("smart_folders", "[]")!!
        set(v) = sp.edit().putString("smart_folders", v).apply()
    /** "Large and simple": bigger text and buttons, fewer items, no hidden gestures, High contrast. */
    var largeMode: Boolean
        get() = sp.getBoolean("large_mode", false)
        set(v) = sp.edit().putBoolean("large_mode", v).apply()

    // Inbox choices are remembered between visits.
    /** newest | oldest | sender | unread */
    var inboxSort: String
        get() = sp.getString("inbox_sort", "newest")!!
        set(v) = sp.edit().putString("inbox_sort", v).apply()
    var groupBySender: Boolean
        get() = sp.getBoolean("group_by_sender", true)
        set(v) = sp.edit().putBoolean("group_by_sender", v).apply()
    /** all | personal | bank | promo | bills | pinned (a saved "otp" from v0.7 falls back to all) */
    /** Plans tab filter: all, travel, courier or others. */
    var plansFilter: String
        get() = sp.getString("plans_filter", "all")!!
        set(v) = sp.edit().putString("plans_filter", v).apply()

    var inboxFilter: String
        get() = sp.getString("inbox_filter", "all")!!
        set(v) = sp.edit().putString("inbox_filter", v).apply()

    /** Seconds the OTP banner stays before it hides itself. */
    var otpBannerSecs: Int
        get() = sp.getInt("otp_banner_secs", 6)
        set(v) = sp.edit().putInt("otp_banner_secs", v).apply()
    /** Keep the OTP off the lock screen and out of notification previews. */
    var otpPrivate: Boolean
        get() = sp.getBoolean("otp_private", true)
        set(v) = sp.edit().putBoolean("otp_private", v).apply()

    /** Days before a due date for the quiet reminder; 0 = off. */
    var reminderDays: Int
        get() = sp.getInt("reminder_days", 2)
        set(v) = sp.edit().putInt("reminder_days", v).apply()
    /** Set once the 0.2 read of old messages for Money and Plans has run. */
    var extractedV2: Boolean
        get() = sp.getBoolean("extracted_v2", false)
        set(v) = sp.edit().putBoolean("extracted_v2", v).apply()

    /** Set once the 0.6 read of old messages for bank balances has run. */
    var extractedV3: Boolean
        get() = sp.getBoolean("extracted_v3", false)
        set(v) = sp.edit().putBoolean("extracted_v3", v).apply()
    /** Set once the 0.8 read of old messages for payees and spend categories has run. */
    var extractedV4: Boolean
        get() = sp.getBoolean("extracted_v4", false)
        set(v) = sp.edit().putBoolean("extracted_v4", v).apply()

    /**
     * 0.8: parts of the Money tab that are worked out from messages and can mislead if a message is
     * read wrongly. Each can be hidden in Settings > Money. Hiding only hides the view; the data stays.
     */
    var moneyShowSpending: Boolean
        get() = sp.getBoolean("money_show_spending", true)
        set(v) = sp.edit().putBoolean("money_show_spending", v).apply()
    var moneyShowPayees: Boolean
        get() = sp.getBoolean("money_show_payees", true)
        set(v) = sp.edit().putBoolean("money_show_payees", v).apply()
    var moneyShowBalances: Boolean
        get() = sp.getBoolean("money_show_balances", true)
        set(v) = sp.edit().putBoolean("money_show_balances", v).apply()
    var moneyShowCards: Boolean
        get() = sp.getBoolean("money_show_cards", true)
        set(v) = sp.edit().putBoolean("money_show_cards", v).apply()
    var moneyShowBills: Boolean
        get() = sp.getBoolean("money_show_bills", true)
        set(v) = sp.edit().putBoolean("money_show_bills", v).apply()
    var moneyShowMonths: Boolean
        get() = sp.getBoolean("money_show_months", true)
        set(v) = sp.edit().putBoolean("money_show_months", v).apply()

    /** Ask before opening any link, not only the ones that look risky. */
    var confirmAllLinks: Boolean
        get() = sp.getBoolean("confirm_all_links", false)
        set(v) = sp.edit().putBoolean("confirm_all_links", v).apply()

    var setupDone: Boolean
        get() = sp.getBoolean("setup_done", false)
        set(v) = sp.edit().putBoolean("setup_done", v).apply()
    var indexedOnce: Boolean
        get() = sp.getBoolean("indexed_once", false)
        set(v) = sp.edit().putBoolean("indexed_once", v).apply()
    var lastSummary: String
        get() = sp.getString("last_summary", "")!!
        set(v) = sp.edit().putString("last_summary", v).apply()

    // Backup
    /** off | daily | weekly */
    var backupSchedule: String
        get() = sp.getString("backup_schedule", "off")!!
        set(v) = sp.edit().putString("backup_schedule", v).apply()
    var backupFolder: String?
        get() = sp.getString("backup_folder", null)
        set(v) = sp.edit().putString("backup_folder", v).apply()
    var backupFolderLabel: String?
        get() = sp.getString("backup_folder_label", null)
        set(v) = sp.edit().putString("backup_folder_label", v).apply()
    var backupKeep: Int
        get() = sp.getInt("backup_keep", 3)
        set(v) = sp.edit().putInt("backup_keep", v).apply()
    var backupEncrypt: Boolean
        get() = sp.getBoolean("backup_encrypt", false)
        set(v) = sp.edit().putBoolean("backup_encrypt", v).apply()
    /** Passphrase for scheduled backups, encrypted with a key held in the Android Keystore. */
    var wrappedPassphrase: String?
        get() = sp.getString("wrapped_pass", null)
        set(v) = sp.edit().putString("wrapped_pass", v).apply()
    var lastBackupAt: Long
        get() = sp.getLong("last_backup_at", 0)
        set(v) = sp.edit().putLong("last_backup_at", v).apply()
    var lastBackupInfo: String
        get() = sp.getString("last_backup_info", "")!!
        set(v) = sp.edit().putString("last_backup_info", v).apply()
    var lastBackupError: String
        get() = sp.getString("last_backup_error", "")!!
        set(v) = sp.edit().putString("last_backup_error", v).apply()

    fun export(): Map<String, Any?> = mapOf(
        "code_alert" to codeAlert, "auto_copy" to autoCopy, "auto_clear_days" to autoClearDays,
        "hide_previews" to hidePreviews, "theme" to theme, "backup_schedule" to backupSchedule, "backup_keep" to backupKeep,
        "color_theme" to colorTheme, "density" to density, "font_size" to fontSize,
        "otp_mask" to otpMask, "otp_copy_masked" to otpCopyMasked, "otp_remask" to otpRemaskSecs, "otp_mask_leave" to otpMaskOnLeave,
        "otp_fallback" to otpFallbackMins, "screen_protect" to screenProtect, "smart_folders" to smartFolders, "large_mode" to largeMode, "inbox_sort" to inboxSort,
        "group_by_sender" to groupBySender, "otp_banner_secs" to otpBannerSecs, "otp_private" to otpPrivate, "reminder_days" to reminderDays,
        "money_show_spending" to moneyShowSpending, "money_show_payees" to moneyShowPayees, "money_show_balances" to moneyShowBalances,
        "money_show_cards" to moneyShowCards, "money_show_bills" to moneyShowBills, "money_show_months" to moneyShowMonths
    )

    fun import(m: Map<String, Any?>) {
        (m["code_alert"] as? String)?.let { if (it in setOf("off", "notif", "popup")) codeAlert = it }
        (m["auto_copy"] as? Boolean)?.let { autoCopy = it }
        (m["auto_clear_days"] as? Int)?.let { autoClearDays = it }
        (m["hide_previews"] as? Boolean)?.let { hidePreviews = it }
        (m["theme"] as? String)?.let { if (it in setOf("system", "light", "dark", "amoled")) theme = it }
        (m["color_theme"] as? String)?.let { if (it in THEMES) colorTheme = it }
        (m["density"] as? String)?.let { if (it in setOf("compact", "comfortable", "spacious")) density = it }
        (m["font_size"] as? Int)?.let { if (it in 12..20) fontSize = it }
        (m["otp_mask"] as? Boolean)?.let { otpMask = it }
        (m["otp_copy_masked"] as? Boolean)?.let { otpCopyMasked = it }
        (m["otp_remask"] as? Int)?.let { if (it in setOf(0, 5, 10, 30)) otpRemaskSecs = it }
        (m["otp_mask_leave"] as? Boolean)?.let { otpMaskOnLeave = it }
        (m["otp_fallback"] as? Int)?.let { if (it in setOf(1, 3, 5, 10)) otpFallbackMins = it }
        (m["screen_protect"] as? Boolean)?.let { screenProtect = it }
        (m["smart_folders"] as? String)?.let { if (it.trimStart().startsWith("[")) smartFolders = it }
        (m["large_mode"] as? Boolean)?.let { largeMode = it }
        (m["inbox_sort"] as? String)?.let { if (it in setOf("newest", "oldest", "sender", "unread")) inboxSort = it }
        (m["group_by_sender"] as? Boolean)?.let { groupBySender = it }
        (m["otp_banner_secs"] as? Int)?.let { if (it in 3..30) otpBannerSecs = it }
        (m["otp_private"] as? Boolean)?.let { otpPrivate = it }
        (m["reminder_days"] as? Int)?.let { if (it in 0..7) reminderDays = it }
        (m["money_show_spending"] as? Boolean)?.let { moneyShowSpending = it }
        (m["money_show_payees"] as? Boolean)?.let { moneyShowPayees = it }
        (m["money_show_balances"] as? Boolean)?.let { moneyShowBalances = it }
        (m["money_show_cards"] as? Boolean)?.let { moneyShowCards = it }
        (m["money_show_bills"] as? Boolean)?.let { moneyShowBills = it }
        (m["money_show_months"] as? Boolean)?.let { moneyShowMonths = it }
    }

    companion object {
        val THEMES = listOf("royal", "teal", "lavender", "copper", "rose", "slate")
    }
}
