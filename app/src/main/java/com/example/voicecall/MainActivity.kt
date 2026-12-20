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
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.provider.ContactsContract
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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
    private lateinit var bookTitle: TextView
    private lateinit var permButton: Button
    private lateinit var bookBox: LinearLayout
    private lateinit var scroll: ScrollView

    private var target: String? = null
    private var contacts: List<Parser.Contact> = emptyList()
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var awaitingConfirm = false
    private var confirmTries = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        if (Build.VERSION.SDK_INT >= 23) {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        setContentView(buildUi())

        tts = TextToSpeech(this) { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.setLanguage(Locale.KOREAN)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) {
                        if (id == ASK) runOnUiThread { listenConfirm() }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        if (id == ASK) runOnUiThread { listenConfirm() }
                    }
                })
                ttsReady = true
            }
        }
        askPermissions()
    }

    override fun onResume() {
        super.onResume()
        if (contacts.isEmpty() && granted(Manifest.permission.READ_CONTACTS)) loadContacts()
        renderBook()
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
            setOnClickListener { awaitingConfirm = false; startListening() }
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
            setOnEditorActionListener { _, _, _ -> handle(input.text.toString(), false); hideKeyboard(); true }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { renderBook() }
            })
        }
        row.addView(input, LinearLayout.LayoutParams(0, dp(56), 1f))
        val find = Button(this).apply {
            this.text = "찾기"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTextColor(Color.WHITE)
            background = rounded(ink, 14)
            setOnClickListener { handle(input.text.toString(), false); hideKeyboard() }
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
            setOnClickListener { awaitingConfirm = false; target?.let { call(it) } }
        }
        root.addView(callButton, lp(14, dp(76)))

        altBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(altBox, lp(10))

        bookTitle = text(20f, bold = true).apply {
            gravity = Gravity.START
            this.text = "내 전화번호부"
        }
        root.addView(bookTitle, lp(32))

        permButton = Button(this).apply {
            this.text = "연락처 권한 허용하기"
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(Color.WHITE)
            background = rounded(ink, 14)
            visibility = View.GONE
            setOnClickListener { requestContactsAgain() }
        }
        root.addView(permButton, lp(10, dp(56)))

        bookBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(bookBox, lp(6))

        scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            addView(root)
        }
        return scroll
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
        val seen = HashSet<String>()
        contacts = list
            .filter { seen.add(it.name + "|" + Parser.digitsOnly(it.number)) }
            .sortedWith(compareBy(java.text.Collator.getInstance(Locale.KOREAN)) { it.name })
        renderBook()
    }

    private fun requestContactsAgain() {
        if (Build.VERSION.SDK_INT >= 23 && shouldShowRequestPermissionRationale(Manifest.permission.READ_CONTACTS)) {
            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), REQ_PERMS)
        } else if (Build.VERSION.SDK_INT >= 23 && !granted(Manifest.permission.READ_CONTACTS)) {
            // "다시 묻지 않음" 상태면 앱 설정 화면으로 보냅니다.
            try {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), REQ_PERMS)
            }
        }
    }

    /** 전화번호부 목록. 입력칸에 글자를 넣으면 이름·번호로 걸러 보여 줍니다. */
    private fun renderBook() {
        if (!::bookBox.isInitialized) return
        bookBox.removeAllViews()
        if (!granted(Manifest.permission.READ_CONTACTS)) {
            bookTitle.text = "내 전화번호부"
            permButton.visibility = View.VISIBLE
            bookBox.addView(text(15f, color = Color.parseColor("#6B5A54")).apply {
                gravity = Gravity.START
                this.text = "연락처 권한을 허용하면 휴대폰 전화번호부를 불러와요."
            }, lp(6))
            return
        }
        permButton.visibility = View.GONE
        val q = input.text.toString().trim()
        val qDigits = Parser.digitsOnly(q)
        val qName = q.replace(Regex("\\s+"), "").lowercase()
        val shown = if (q.isEmpty()) contacts else contacts.filter {
            (qName.isNotEmpty() && it.name.replace(Regex("\\s+"), "").lowercase().contains(qName)) ||
                (qDigits.length >= 2 && Parser.digitsOnly(it.number).contains(qDigits))
        }
        bookTitle.text = if (q.isEmpty()) "내 전화번호부 (${contacts.size}명)" else "검색 결과 (${shown.size}명)"
        if (contacts.isEmpty()) {
            bookBox.addView(text(15f).apply { gravity = Gravity.START; this.text = "저장된 연락처가 없어요." }, lp(6))
            return
        }
        val limit = 300
        for (c in shown.take(limit)) {
            bookBox.addView(Button(this).apply {
                this.text = "${c.name}   ${Parser.format(c.number)}"
                isAllCaps = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setTextColor(ink)
                setPadding(dp(16), 0, dp(16), 0)
                background = rounded(Color.WHITE, 12, Color.parseColor("#F1CFC2"))
                setOnClickListener {
                    altBox.removeAllViews()
                    show(Parser.digitsOnly(c.number), c.name, false)
                    scroll.smoothScrollTo(0, numberView.top - dp(20))
                }
            }, lp(6, dp(56)))
        }
        if (shown.size > limit) {
            bookBox.addView(text(14f).apply {
                this.text = "${shown.size - limit}명 더 있어요. 이름을 입력해서 찾아보세요."
            }, lp(8))
        }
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
        val results = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty()
        if (requestCode == REQ_CONFIRM) {
            onConfirmAnswer(if (resultCode == RESULT_OK) results else emptyList())
            return
        }
        if (requestCode != REQ_SPEECH) return
        if (resultCode != RESULT_OK || results.isEmpty()) {
            status.text = "잘 못 들었어요. 다시 눌러 말해 주세요."
            return
        }
        // 여러 후보 중 번호로 읽히는 것을 먼저, 없으면 이름으로 찾기
        val best = results.firstOrNull { Parser.parseNumber(it).isNotEmpty() }
            ?: results.firstOrNull { Parser.matchContacts(it, contacts).isNotEmpty() }
            ?: results[0]
        input.setText(best)
        handle(best, true)
    }

    // ───────── 결과 처리 ─────────

    private fun handle(raw: String, voice: Boolean) {
        awaitingConfirm = false
        val text = raw.trim()
        altBox.removeAllViews()
        if (text.isEmpty()) return

        val num = Parser.parseNumber(text)
        if (num.isNotEmpty()) {
            val who = contacts.firstOrNull { Parser.digitsOnly(it.number) == num }?.name
            show(num, who, voice)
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
        show(Parser.digitsOnly(first.number), first.name, voice)
        for (c in found.drop(1).take(3)) {
            altBox.addView(Button(this).apply {
                this.text = "${c.name}  ${Parser.format(c.number)}"
                isAllCaps = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                setTextColor(ink)
                background = rounded(Color.parseColor("#FFE3D8"), 14)
                setOnClickListener {
                    altBox.removeAllViews()
                    show(Parser.digitsOnly(c.number), c.name, true)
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

    private fun show(num: String, name: String?, voice: Boolean) {
        target = num
        numberView.text = Parser.format(num)
        whoView.text = name ?: "저장되지 않은 번호"
        callButton.text = if (name != null) "📞  ${name}에게 전화" else "📞  이 번호로 전화"
        callButton.visibility = View.VISIBLE
        val spoken = Parser.format(num).split("-").joinToString(", ") { it.toCharArray().joinToString(" ") }
        if (voice) {
            awaitingConfirm = true
            confirmTries = 0
            status.text = "“네” 하면 전화를 걸어요"
            ask("${name ?: ""} $spoken. 전화할까요?")
        } else {
            status.text = "번호가 맞는지 확인하고 아래 버튼을 누르세요"
            tts?.speak("${name ?: ""} $spoken", TextToSpeech.QUEUE_FLUSH, null, "num")
        }
    }

    // ───────── 음성으로 "네" 하면 전화 ─────────

    private fun ask(sentence: String) {
        if (ttsReady && tts != null) {
            tts?.speak(sentence, TextToSpeech.QUEUE_FLUSH, null, ASK)
        } else {
            listenConfirm()
        }
    }

    private fun listenConfirm() {
        if (!awaitingConfirm) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "전화할까요? “네” 또는 “아니요”")
        }
        try {
            startActivityForResult(intent, REQ_CONFIRM)
        } catch (e: ActivityNotFoundException) {
            awaitingConfirm = false
            status.text = "아래 버튼을 눌러 전화하세요"
        }
    }

    private fun onConfirmAnswer(answers: List<String>) {
        if (!awaitingConfirm) return
        val said = answers.map { it.replace(Regex("[\\s.!?,]"), "").lowercase() }
        when {
            said.any { isNo(it) } -> {
                awaitingConfirm = false
                status.text = "취소했어요. 다시 말하려면 마이크를 누르세요"
                tts?.speak("취소했어요", TextToSpeech.QUEUE_FLUSH, null, "cancel")
            }
            said.any { isYes(it) } -> {
                awaitingConfirm = false
                status.text = "전화를 겁니다"
                target?.let { call(it) }
            }
            confirmTries < 1 -> {
                confirmTries++
                status.text = "“네” 또는 “아니요”로 말씀해 주세요"
                ask("네 또는 아니요로 말씀해 주세요")
            }
            else -> {
                awaitingConfirm = false
                status.text = "아래 버튼을 눌러 전화하세요"
            }
        }
    }

    private fun isNo(s: String): Boolean =
        s == "노" || listOf("아니", "아뇨", "취소", "그만", "싫어", "안돼", "안걸어", "하지마", "잠깐", "no").any { s.contains(it) }

    private fun isYes(s: String): Boolean =
        s in setOf("네", "내", "예", "응", "어", "엉", "넵", "넹", "옙", "ㅇㅇ", "ok", "okay", "yes", "오케이") ||
            listOf("네", "예", "응", "넵").any { s.startsWith(it) } ||
            listOf("걸어", "전화해", "그래", "좋아", "맞아", "부탁", "해줘", "해주세요").any { s.contains(it) }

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
        private const val REQ_CONFIRM = 3
        private const val ASK = "ask"
    }
}
