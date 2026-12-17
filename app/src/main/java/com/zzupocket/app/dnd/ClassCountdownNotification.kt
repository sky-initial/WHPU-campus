package com.zzupocket.app.dnd

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import com.zzupocket.app.MainActivity
import com.zzupocket.app.R
import com.zzupocket.app.ui.nav.AppRoutes
import java.time.Duration
import java.time.Instant

internal enum class CountdownDndAction { NONE, BOOK, CANCEL_BOOK, TURN_ON_DND, TURN_OFF_DND }

internal data class CountdownPostResult(
    val posted: Boolean,
    val promotableCharacteristics: Boolean = false,
    val canPostPromoted: Boolean = false,
)

internal class ClassCountdownNotification(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun canPost(): Boolean = manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    fun canPostPromoted(): Boolean = Build.VERSION.SDK_INT >= 36 && manager.canPostPromotedNotifications()

    private fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL,
            "上课实时提醒",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "课前与上课实时倒计时（支持 Android 16 实时通知与灵动岛/流体云）"
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    fun clearTest() {
        manager.cancel(TEST_ID)
    }

    fun show(
        countdown: ClassCountdown?,
        now: Instant,
        dndAction: CountdownDndAction = CountdownDndAction.NONE,
        canBookDirectly: Boolean = false,
        isTest: Boolean = false,
    ): CountdownPostResult {
        if (countdown == null || !canPost()) {
            if (isTest) {
                manager.cancel(TEST_ID)
            } else {
                manager.cancel(PRE_CLASS_ID)
                manager.cancel(IN_CLASS_ID)
            }
            return CountdownPostResult(false, canPostPromoted = canPostPromoted())
        }
        val id = when {
            isTest -> TEST_ID
            countdown.inClass -> IN_CLASS_ID
            else -> PRE_CLASS_ID
        }
        if (!isTest) manager.cancel(if (countdown.inClass) PRE_CLASS_ID else IN_CLASS_ID)

        val deadline = countdown.deadline.toEpochMilli()
        val title = countdown.titleText()
        val subtitle = countdown.subtitleText(now)
        val shortChip = countdown.shortChipText(now)
        val progress = countdown.progress(now)
        val signature = "$title|$subtitle|$shortChip|$progress|$dndAction|$canBookDirectly|$deadline|$isTest"
        if (!isTest && manager.activeNotifications.any {
            it.id == id && it.notification.extras.getString(EXTRA_SIGNATURE) == signature
        }) {
            return CountdownPostResult(true, promotableCharacteristics = true, canPostPromoted = canPostPromoted())
        }

        ensureChannel()
        val open = PendingIntent.getActivity(
            context,
            id,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(AppRoutes.EXTRA_ROUTE, if (isTest) AppRoutes.CLASS_DND else AppRoutes.SCHEDULE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val start = countdown.lesson.start.toEpochMilli()
        val hideAction = if (isTest) ACTION_CLEAR_TEST else ACTION_HIDE
        val hide = PendingIntent.getBroadcast(
            context,
            id,
            Intent(context, ClassDndReceiver::class.java)
                .setAction(hideAction)
                .setData(Uri.parse("class-countdown://hide/$start")),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val dismiss = PendingIntent.getBroadcast(
            context,
            id,
            Intent(context, ClassDndReceiver::class.java)
                .setAction(if (isTest) ACTION_CLEAR_TEST else ACTION_DISMISS)
                .setData(Uri.parse("class-countdown://dismiss/$start/$deadline")),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_focus)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(open)
            .setDeleteIntent(dismiss)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_EVENT)
            .setWhen(deadline)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setTimeoutAfter(Duration.between(now, countdown.deadline).toMillis().coerceAtLeast(1))
            .addExtras(Bundle().apply { putString(EXTRA_SIGNATURE, signature) })

        val dndButtonLabel = when (dndAction) {
            CountdownDndAction.BOOK -> "预约免打扰"
            CountdownDndAction.CANCEL_BOOK -> "取消免打扰"
            CountdownDndAction.TURN_ON_DND -> "开启免打扰"
            CountdownDndAction.TURN_OFF_DND -> "关闭免打扰"
            CountdownDndAction.NONE -> null
        }
        if (dndButtonLabel != null) {
            val dndIntent = when {
                isTest -> PendingIntent.getBroadcast(
                    context,
                    id + 100,
                    Intent(context, ClassDndReceiver::class.java)
                        .setAction(ACTION_TOGGLE_TEST_DND)
                        .setData(Uri.parse("class-countdown://test-dnd/${if (countdown.inClass) 1 else 0}")),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                (dndAction == CountdownDndAction.BOOK || dndAction == CountdownDndAction.TURN_ON_DND) && !canBookDirectly ->
                    PendingIntent.getActivity(
                        context,
                        id + 100,
                        Intent(context, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            .putExtra(AppRoutes.EXTRA_ROUTE, AppRoutes.CLASS_DND),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                dndAction == CountdownDndAction.BOOK || dndAction == CountdownDndAction.TURN_ON_DND ->
                    PendingIntent.getBroadcast(
                        context,
                        id + 100,
                        Intent(context, ClassDndReceiver::class.java)
                            .setAction(ACTION_BOOK_DND)
                            .setData(Uri.parse("class-countdown://book/$start")),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                else -> PendingIntent.getBroadcast(
                    context,
                    id + 100,
                    Intent(context, ClassDndReceiver::class.java)
                        .setAction(ACTION_CANCEL_BOOK_DND)
                        .setData(Uri.parse("class-countdown://cancel-book/$start")),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
            builder.addAction(Notification.Action.Builder(null, dndButtonLabel, dndIntent).build())
        }
        builder.addAction(
            Notification.Action.Builder(null, if (isTest) "关闭测试" else "隐藏本节", hide).build(),
        )

        if (Build.VERSION.SDK_INT >= 36) {
            builder.addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
            builder.setShortCriticalText(shortChip)
            builder.setStyle(
                Notification.ProgressStyle()
                    .setProgress(progress)
                    .setStyledByProgress(true)
                    .addProgressSegment(Notification.ProgressStyle.Segment(1000)),
            )
        }

        val notification = builder.build()
        val promotable = Build.VERSION.SDK_INT >= 36 && notification.hasPromotableCharacteristics()
        return try {
            manager.notify(id, notification)
            CountdownPostResult(
                posted = true,
                promotableCharacteristics = promotable,
                canPostPromoted = canPostPromoted(),
            )
        } catch (_: SecurityException) {
            manager.cancel(id)
            CountdownPostResult(false, promotableCharacteristics = promotable, canPostPromoted = canPostPromoted())
        }
    }

    companion object {
        const val CHANNEL = "class_countdown_live"
        const val ACTION_HIDE = "com.whpupocket.app.HIDE_CLASS_COUNTDOWN"
        const val ACTION_DISMISS = "com.whpupocket.app.DISMISS_CLASS_COUNTDOWN"
        const val ACTION_BOOK_DND = "com.whpupocket.app.BOOK_CLASS_DND"
        const val ACTION_CANCEL_BOOK_DND = "com.whpupocket.app.CANCEL_BOOK_CLASS_DND"
        const val ACTION_CLEAR_TEST = "com.whpupocket.app.CLEAR_TEST_CLASS_COUNTDOWN"
        const val ACTION_TOGGLE_TEST_DND = "com.whpupocket.app.TOGGLE_TEST_CLASS_DND"
        private const val EXTRA_SIGNATURE = "whpu_countdown_signature"
        private const val PRE_CLASS_ID = 4320
        private const val IN_CLASS_ID = 4321
        private const val TEST_ID = 4322
    }
}
