package com.example.voicecall

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

class MainActivity : Activity() {

    private val accent = Color.parseColor("#FF4F2E")
    private val ink = Color.parseColor("#1D1411")
    private val bg = Color.parseColor("#FFF6F2")

    private lateinit var status: TextView
    private lateinit var input: EditText
    private lateinit var numberView: TextView
    private lateinit var whoView: TextView
    private lateinit var callButton: Button
    private lateinit var altBox: LinearLayout

    private var target: String? = null
    private var contacts: List<Parser.Contact> = emptyList()
    private var tts: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        if (Build.VERSION.SDK_INT >= 23) {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        setContentView(buildUi())

        tts = TextToSpeech(this) { st ->
            if (st == TextToSpeech.SUCCESS) tts?.setLanguage(Locale.KOREAN)
        }
        askPermissions()
    }

    override fun onDestroy() {
        tts?.shutdown()
        super.onDestroy()
    }

    // ───────── 화면 ─────────

    private fun dp(v: Int) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics
    ).toInt()

    private fun rounded(color: Int, radius: Int, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (stroke != 0) setStroke(dp(2), stroke)
    }

    private fun text(size: Float, bold: Boolean = false, color: Int = ink) = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
    }

    private fun lp(top: Int = 0, h: Int = LinearLayout.LayoutParams.WRAP_CONTENT) =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, h).apply { topMargin = dp(top) }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(32))
        }

        root.addView(text(30f, bold = true).apply { this.text = "음성 전화" })
        root.addView(text(16f, color = Color.parseColor("#6B5A54")).apply {
            this.text = "마이크를 누르고 번호를 불러 주세요.\n예: “공일공 일이삼사 오육칠팔”, “엄마한테 전화해”"
        }, lp(6))

        val mic = Button(this).apply {
            this.text = "🎤  말하기"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            background = rounded(accent, 32)
            setOnClickListener { startListening() }
        }
        root.addView(mic, lp(24, dp(150)))

        status = text(17f, bold = true).apply { this.text = "눌러서 말하기" }
        root.addView(status, lp(14))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        input = EditText(this).apply {
            hint = "또는 번호·이름 입력"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            background = rounded(Color.WHITE, 14, Color.parseColor("#F1CFC2"))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setOnEditorActionListener { _, _, _ -> handle(input.text.toString()); hideKeyboard(); true }
        }
        row.addView(input, LinearLayout.LayoutParams(0, dp(56), 1f))
        val find = Button(this).apply {
            this.text = "찾기"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTextColor(Color.WHITE)
            background = rounded(ink, 14)
            setOnClickListener { handle(input.text.toString()); hideKeyboard() }
        }
        row.addView(find, LinearLayout.LayoutParams(dp(84), dp(56)).apply { leftMargin = dp(8) })
        root.addView(row, lp(16))

        numberView = text(36f, bold = true)
        root.addView(numberView, lp(24))
        whoView = text(18f)
        root.addView(whoView, lp(2))

        callButton = Button(this).apply {
            this.text = "📞  전화 걸기"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            background = rounded(Color.parseColor("#1F9D55"), 20)
            visibility = View.GONE
            setOnClickListener { target?.let { call(it) } }
        }
        root.addView(callButton, lp(14, dp(76)))

        altBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(altBox, lp(10))

        return ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            addView(root)
        }
    }

    private fun hideKeyboard() {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(input.windowToken, 0)
    }

    // ───────── 권한 ─────────

    private fun granted(p: String) =
        Build.VERSION.SDK_INT < 23 || checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun askPermissions() {
        val need = listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
            .filter { !granted(it) }
        if (need.isEmpty() || Build.VERSION.SDK_INT < 23) {
            loadContacts()
        } else {
            requestPermissions(need.toTypedArray(), REQ_PERMS)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == REQ_PERMS) loadContacts()
    }

    private fun loadContacts() {
        if (!granted(Manifest.permission.READ_CONTACTS)) return
        val list = ArrayList<Parser.Contact>()
        try {
            contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    val num = c.getString(1) ?: continue
                    list.add(Parser.Contact(name, num))
                }
            }
        } catch (e: Exception) {
            // 연락처를 못 읽어도 번호로 거는 기능은 그대로 씁니다.
        }
        contacts = list
    }

    // ───────── 음성 인식 ─────────

    private fun startListening() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "번호나 이름을 말하세요")
        }
        try {
            status.text = "듣고 있어요…"
            startActivityForResult(intent, REQ_SPEECH)
        } catch (e: ActivityNotFoundException) {
            status.text = "음성 인식 앱이 없어요. Google 앱을 설치하거나 업데이트해 주세요."
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_SPEECH) return
        val results = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty()
        if (resultCode != RESULT_OK || results.isEmpty()) {
            status.text = "잘 못 들었어요. 다시 눌러 말해 주세요."
            return
        }
        // 여러 후보 중 번호로 읽히는 것을 먼저, 없으면 이름으로 찾기
        val best = results.firstOrNull { Parser.parseNumber(it).isNotEmpty() }
            ?: results.firstOrNull { Parser.matchContacts(it, contacts).isNotEmpty() }
            ?: results[0]
        input.setText(best)
        handle(best)
    }

    // ───────── 결과 처리 ─────────

    private fun handle(raw: String) {
        val text = raw.trim()
        altBox.removeAllViews()
        if (text.isEmpty()) return

        val num = Parser.parseNumber(text)
        if (num.isNotEmpty()) {
            val who = contacts.firstOrNull { Parser.digitsOnly(it.number) == num }?.name
            show(num, who)
            return
        }

        val found = Parser.matchContacts(text, contacts)
        if (found.isEmpty()) {
            clear()
            status.text = if (contacts.isEmpty() && !granted(Manifest.permission.READ_CONTACTS))
                "“$text” — 번호를 알아듣지 못했어요. 연락처 권한을 켜면 이름으로도 찾을 수 있어요."
            else
                "“$text” — 맞는 번호나 이름이 없어요. 숫자를 한 자리씩 불러 주세요."
            return
        }
        val first = found[0]
        show(Parser.digitsOnly(first.number), first.name)
        for (c in found.drop(1).take(3)) {
            altBox.addView(Button(this).apply {
                this.text = "${c.name}  ${Parser.format(c.number)}"
                isAllCaps = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                setTextColor(ink)
                background = rounded(Color.parseColor("#FFE3D8"), 14)
                setOnClickListener {
                    altBox.removeAllViews()
                    show(Parser.digitsOnly(c.number), c.name)
                }
            }, lp(8, dp(56)))
        }
    }

    private fun clear() {
        target = null
        numberView.text = ""
        whoView.text = ""
        callButton.visibility = View.GONE
    }

    private fun show(num: String, name: String?) {
        target = num
        numberView.text = Parser.format(num)
        whoView.text = name ?: "저장되지 않은 번호"
        callButton.text = if (name != null) "📞  ${name}에게 전화" else "📞  이 번호로 전화"
        callButton.visibility = View.VISIBLE
        status.text = "번호가 맞는지 확인하고 아래 버튼을 누르세요"
        val spoken = Parser.format(num).split("-").joinToString(", ") { it.toCharArray().joinToString(" ") }
        tts?.speak("${name ?: ""} $spoken", TextToSpeech.QUEUE_FLUSH, null, "num")
    }

    private fun call(num: String) {
        val uri = Uri.parse("tel:" + Uri.encode(num))
        val intent = if (granted(Manifest.permission.CALL_PHONE))
            Intent(Intent.ACTION_CALL, uri) else Intent(Intent.ACTION_DIAL, uri)
        try {
            startActivity(intent)
        } catch (e: Exception) {
            startActivity(Intent(Intent.ACTION_DIAL, uri))
        }
    }

    companion object {
        private const val REQ_SPEECH = 1
        private const val REQ_PERMS = 2
    }
}
