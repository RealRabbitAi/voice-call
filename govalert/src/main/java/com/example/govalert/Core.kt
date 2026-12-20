package com.example.govalert

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

const val KAKAO = "com.kakao.talk"

/** 설정과 받은 기록을 휴대폰 안에만 저장합니다. */
object Store {
    private const val PREFS = "gov"

    val DEFAULT_KEYWORDS = listOf(
        "국민비서", "정부24", "행정안전부", "국세청", "홈택스", "손택스", "지방세", "위택스",
        "국민건강보험", "건강보험", "국민연금", "근로복지공단", "고용노동부", "고용24",
        "경찰청", "경찰서", "법원", "검찰", "병무청", "관세청", "우체국", "질병관리청",
        "보건소", "교육청", "시청", "구청", "군청", "도청", "주민센터", "행정복지센터",
        "소방", "국토교통부", "보건복지부", "복지로", "주민등록", "민원"
    )

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun keywords(c: Context): List<String> =
        p(c).getString("kw", null)?.split("\n")?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?: DEFAULT_KEYWORDS

    fun saveKeywords(c: Context, text: String) {
        p(c).edit().putString("kw", text).apply()
    }

    fun matchBody(c: Context) = p(c).getBoolean("body", false)
    fun setMatchBody(c: Context, on: Boolean) = p(c).edit().putBoolean("body", on).apply()

    data class Item(val time: Long, val title: String, val text: String, val keyword: String)

    fun history(c: Context): List<Item> =
        p(c).getString("hist", "")!!.split("\n").mapNotNull { line ->
            val f = line.split("\t")
            if (f.size < 4) null else Item(f[0].toLongOrNull() ?: 0L, f[1], f[2], f[3])
        }

    fun addHistory(c: Context, item: Item) {
        val clean = { s: String -> s.replace('\t', ' ').replace('\n', ' ') }
        val line = "${item.time}\t${clean(item.title)}\t${clean(item.text)}\t${clean(item.keyword)}"
        val all = (listOf(line) + p(c).getString("hist", "")!!.split("\n").filter { it.isNotBlank() }).take(50)
        p(c).edit().putString("hist", all.joinToString("\n")).apply()
    }

    fun clearHistory(c: Context) = p(c).edit().remove("hist").apply()
}

/** 관공서 메시지를 내 알림으로 띄웁니다. */
object Notifier {
    private const val CH = "gov_alert"

    fun canPost(c: Context) = Build.VERSION.SDK_INT < 33 ||
        c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun ensureChannel(c: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CH, "관공서 메시지", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "카카오톡으로 온 관공서 메시지"
                enableVibration(true)
            }
            c.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    fun show(c: Context, title: String, text: String, original: PendingIntent?) {
        if (!canPost(c)) return
        ensureChannel(c)
        val open = original ?: c.packageManager.getLaunchIntentForPackage(KAKAO)?.let {
            PendingIntent.getActivity(c, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(c, CH) else Notification.Builder(c)
        b.setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("🏛 $title")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setAutoCancel(true)
        if (Build.VERSION.SDK_INT < 26) {
            @Suppress("DEPRECATION")
            b.setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL)
        }
        if (open != null) b.setContentIntent(open)
        c.getSystemService(NotificationManager::class.java)
            .notify((System.currentTimeMillis() % 1_000_000).toInt(), b.build())
    }
}
