package com.example.govalert

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * 휴대폰에 뜨는 카카오톡 알림만 살펴보고,
 * 보낸 곳(알림 제목·채팅방 이름)에 관공서 키워드가 있으면 따로 알려 줍니다.
 * 알림 내용은 휴대폰 밖으로 보내지 않습니다.
 */
class GovListenerService : NotificationListenerService() {

    private var lastKey = ""
    private var lastTime = 0L

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName != KAKAO) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val ex = n.extras ?: return
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val sub = ex.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val room = ex.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()

        val sender = listOf(title, sub, room).filter { it.isNotBlank() }.joinToString(" ")
        val keywords = Store.keywords(this)
        val hit = keywords.firstOrNull { sender.contains(it) }
            ?: if (Store.matchBody(this)) keywords.firstOrNull { text.contains(it) } else null
        if (hit == null) return

        // 같은 메시지가 여러 번 올라오는 것 막기
        val now = System.currentTimeMillis()
        val key = "$sender|$text"
        if (key == lastKey && now - lastTime < 15_000) return
        lastKey = key
        lastTime = now

        val name = title.ifBlank { room }.ifBlank { sub }.ifBlank { "관공서" }
        Store.addHistory(this, Store.Item(now, name, text, hit))
        Notifier.show(this, name, text.ifBlank { "새 메시지가 왔어요" }, n.contentIntent)
    }
}
