package com.example.govalert

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private val blue = Color.parseColor("#1F4FD6")
    private val ink = Color.parseColor("#14171F")
    private val bg = Color.parseColor("#F3F6FF")
    private val muted = Color.parseColor("#5B6275")

    private lateinit var accessText: TextView
    private lateinit var accessButton: Button
    private lateinit var notifyText: TextView
    private lateinit var keywordsBox: EditText
    private lateinit var historyBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        if (Build.VERSION.SDK_INT >= 23) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        setContentView(buildUi())
        if (!Notifier.canPost(this) && Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        refresh()
    }

    // ───────── 화면 ─────────

    private fun dp(v: Int) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics
    ).toInt()

    private fun box(color: Int, radius: Int, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (stroke != 0) setStroke(dp(1), stroke)
    }

    private fun label(size: Float, bold: Boolean = false, color: Int = ink) = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun button(textValue: String, fill: Int, fg: Int = Color.WHITE) = Button(this).apply {
        text = textValue
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        setTextColor(fg)
        background = box(fill, 14)
    }

    private fun lp(top: Int = 0, h: Int = LinearLayout.LayoutParams.WRAP_CONTENT) =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, h).apply { topMargin = dp(top) }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(40))
        }

        root.addView(label(30f, bold = true).apply { text = "관공서 알림" })
        root.addView(label(16f, color = muted).apply {
            text = "카카오톡으로 온 메시지 중 관공서에서 보낸 것만 골라 따로 알려 줘요. " +
                "카카오톡에 로그인하지 않고, 휴대폰에 뜨는 알림만 휴대폰 안에서 살펴봐요."
        }, lp(6))

        // 1. 알림 접근 권한
        root.addView(label(19f, bold = true).apply { text = "1. 알림 읽기 허용" }, lp(28))
        accessText = label(16f)
        root.addView(accessText, lp(6))
        accessButton = button("알림 접근 허용하러 가기", blue).apply {
            setOnClickListener { openListenerSettings() }
        }
        root.addView(accessButton, lp(10, dp(56)))
        root.addView(button("설정이 회색으로 막혀 있다면", Color.WHITE, blue).apply {
            background = box(Color.WHITE, 14, blue)
            setOnClickListener { openAppInfo() }
        }, lp(8, dp(52)))
        root.addView(label(14f, color = muted).apply {
            text = "직접 설치한 앱은 안드로이드가 막을 수 있어요. 버튼을 누르면 앱 정보가 열려요. " +
                "오른쪽 위 ⋮ → ‘제한된 설정 허용’을 누른 뒤 다시 위 버튼을 누르세요."
        }, lp(6))

        // 2. 내 알림 표시 권한
        root.addView(label(19f, bold = true).apply { text = "2. 알림 표시 허용" }, lp(28))
        notifyText = label(16f)
        root.addView(notifyText, lp(6))
        root.addView(button("테스트 알림 보내기", ink).apply {
            setOnClickListener {
                if (!Notifier.canPost(this@MainActivity) && Build.VERSION.SDK_INT >= 33) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                } else {
                    Notifier.show(this@MainActivity, "테스트 (국민비서)", "관공서 알림이 이렇게 표시돼요.", null)
                }
            }
        }, lp(10, dp(56)))

        // 3. 키워드
        root.addView(label(19f, bold = true).apply { text = "3. 관공서 이름 (한 줄에 하나)" }, lp(28))
        root.addView(label(14f, color = muted).apply {
            text = "보낸 곳 이름이나 채팅방 이름에 아래 단어가 들어 있으면 알려 드려요."
        }, lp(4))
        keywordsBox = EditText(this).apply {
            setText(Store.keywords(this@MainActivity).joinToString("\n"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            minLines = 6
            maxLines = 12
            gravity = Gravity.TOP or Gravity.START
            background = box(Color.WHITE, 12, Color.parseColor("#C9D3F2"))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        root.addView(keywordsBox, lp(8))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("저장", blue).apply {
            setOnClickListener {
                Store.saveKeywords(this@MainActivity, keywordsBox.text.toString())
                text = "저장했어요"
                postDelayed({ text = "저장" }, 1500)
            }
        }, LinearLayout.LayoutParams(0, dp(52), 1f))
        row.addView(button("기본값으로", Color.WHITE, blue).apply {
            background = box(Color.WHITE, 14, blue)
            setOnClickListener {
                val d = Store.DEFAULT_KEYWORDS.joinToString("\n")
                keywordsBox.setText(d)
                Store.saveKeywords(this@MainActivity, d)
            }
        }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { leftMargin = dp(8) })
        root.addView(row, lp(8))

        root.addView(CheckBox(this).apply {
            text = "메시지 내용에 이 단어가 있어도 알리기 (친구 대화도 걸릴 수 있어요)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(ink)
            isChecked = Store.matchBody(this@MainActivity)
            setOnCheckedChangeListener { _, on -> Store.setMatchBody(this@MainActivity, on) }
        }, lp(10))

        // 4. 받은 기록
        root.addView(label(19f, bold = true).apply { text = "최근 받은 관공서 메시지" }, lp(28))
        historyBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(historyBox, lp(6))
        root.addView(button("기록 지우기", Color.WHITE, muted).apply {
            background = box(Color.WHITE, 14, Color.parseColor("#C9D3F2"))
            setOnClickListener { Store.clearHistory(this@MainActivity); refresh() }
        }, lp(10, dp(48)))

        root.addView(label(13f, color = muted).apply {
            text = "주의: 이름만 보고 고르기 때문에 관공서를 사칭한 메시지도 알림이 올 수 있어요. " +
                "링크를 누르거나 돈·개인정보를 요구하면 해당 기관에 직접 확인하세요."
        }, lp(24))

        return ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            addView(root)
        }
    }

    // ───────── 상태 ─────────

    private fun listenerEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        return flat.contains(packageName)
    }

    private fun refresh() {
        val on = listenerEnabled()
        accessText.text = if (on) "✅ 켜져 있어요. 카카오톡 알림을 살펴보고 있어요."
        else "❌ 꺼져 있어요. 아래 버튼을 눌러 ‘관공서 알림’을 켜 주세요."
        accessButton.text = if (on) "알림 접근 설정 열기" else "알림 접근 허용하러 가기"

        notifyText.text = if (Notifier.canPost(this)) "✅ 알림을 보낼 수 있어요."
        else "❌ 알림 표시가 꺼져 있어요. 아래 버튼을 눌러 허용해 주세요."

        historyBox.removeAllViews()
        val items = Store.history(this)
        if (items.isEmpty()) {
            historyBox.addView(label(15f, color = muted).apply { text = "아직 받은 메시지가 없어요." })
            return
        }
        val fmt = SimpleDateFormat("M월 d일 a h:mm", Locale.KOREAN)
        for (item in items) {
            historyBox.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = box(Color.WHITE, 12, Color.parseColor("#DCE3F7"))
                setPadding(dp(14), dp(10), dp(14), dp(12))
                addView(label(13f, color = muted).apply { text = "${fmt.format(Date(item.time))} · ‘${item.keyword}’" })
                addView(label(17f, bold = true).apply { text = item.title })
                if (item.text.isNotBlank()) addView(label(15f).apply { text = item.text })
                setOnClickListener { openKakao() }
            }, lp(8))
        }
    }

    private fun openListenerSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (e: Exception) {
            openAppInfo()
        }
    }

    private fun openAppInfo() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        } catch (e: Exception) { }
    }

    private fun openKakao() {
        packageManager.getLaunchIntentForPackage(KAKAO)?.let { startActivity(it) }
    }
}
