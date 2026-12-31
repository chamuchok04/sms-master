package `in`.acmpro.smsmaster.work

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import `in`.acmpro.smsmaster.data.Bg
import `in`.acmpro.smsmaster.data.Changes
import `in`.acmpro.smsmaster.data.Db
import `in`.acmpro.smsmaster.data.Derive
import `in`.acmpro.smsmaster.data.Reminders
import `in`.acmpro.smsmaster.data.Prefs
import `in`.acmpro.smsmaster.data.SmsStore
import `in`.acmpro.smsmaster.msg.Notifier
import java.util.concurrent.TimeUnit

/** Daily tidy-up (old OTPs, held spam), due date reminders and the automatic backup. Runs on the phone only. */
object Jobs {
    const val TIDY = 1
    const val BACKUP = 2
    const val REMIND = 3
    private val DAY = TimeUnit.DAYS.toMillis(1)

    fun scheduleAll(ctx: Context) {
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        val cn = ComponentName(ctx, JobsService::class.java)
        if (js.getPendingJob(TIDY) == null) {
            js.schedule(JobInfo.Builder(TIDY, cn).setPeriodic(DAY).setPersisted(true).setRequiresDeviceIdle(false).build())
        }
        if (js.getPendingJob(REMIND) == null) {
            js.schedule(JobInfo.Builder(REMIND, cn).setPeriodic(DAY / 2).setPersisted(true).build())
        }
        scheduleBackup(ctx)
    }

    fun scheduleBackup(ctx: Context) {
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        val p = Prefs(ctx)
        if (p.backupSchedule == "off" || p.backupFolder == null) { js.cancel(BACKUP); return }
        val period = if (p.backupSchedule == "weekly") DAY * 7 else DAY
        js.schedule(JobInfo.Builder(BACKUP, ComponentName(ctx, JobsService::class.java))
            .setPeriodic(period).setRequiresCharging(true).setPersisted(true).build())
    }

    /** Deletes code messages older than the chosen days, and Quiet box items older than 30 days. */
    fun tidy(ctx: Context): Int {
        val p = Prefs(ctx)
        val db = Db.get(ctx)
        var removed = 0
        if (p.autoClearDays > 0) {
            val cut = System.currentTimeMillis() - p.autoClearDays * DAY
            val ids = db.codeIdsOlderThan(cut)
            if (ids.isNotEmpty()) {
                val store = SmsStore(ctx)
                if (store.isDefault()) removed = store.deleteSms(ids)
                db.deleteCodes(ids)
            }
        }
        db.emptyQuietOlderThan(System.currentTimeMillis() - 30 * DAY)
        if (removed > 0) Changes.fire()
        return removed
    }
}

class JobsService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        Bg.run {
            var retry = false
            try {
                when (params.jobId) {
                    Jobs.TIDY -> Jobs.tidy(app)
                    Jobs.REMIND -> { Derive.ensure(app); Reminders.check(app) }
                    Jobs.BACKUP -> try {
                        Backup.toFolder(app, auto = true)
                    } catch (e: Exception) {
                        val msg = when (e) {
                            is NeedPassphrase -> "The passphrase for locked backups needs to be set again."
                            is SecurityException -> "SMS Master lost access to the backup folder. Choose it again."
                            else -> e.message ?: "Backup failed."
                        }
                        Prefs(app).lastBackupError = msg
                        Notifier.system(app, 55001, "Automatic backup didn't run", msg)
                        retry = e !is NeedPassphrase && e !is SecurityException
                    }
                }
            } finally { jobFinished(params, retry) }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}
