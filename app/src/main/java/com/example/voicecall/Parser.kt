package com.example.voicecall

/** 말한 문장을 전화번호나 연락처 이름으로 바꿉니다. */
object Parser {

    private val STRIP = Regex(
        "(번호?)?\\s*(에게|한테|께|에다가|으로|로)?\\s*(전화|통화|콜)\\s*(좀)?\\s*" +
            "(걸어|해|연결해|부탁해|하기|해줄래|해 줄래)?\\s*(줘|주세요|줄래|봐|요)?[.!?\\s]*$"
    )
    private val LEADING = Regex("^(전화\\s*번호|번호|전화)\\s*")
    private val SPLIT = Regex("[\\s\\-.,·()]+|에|의|다시|하고")
    private val ALLOWED = Regex("[0-9공영빵일이삼사오육륙칠팔구십백천]+")

    private val DIGIT = mapOf(
        '공' to 0, '영' to 0, '빵' to 0, '일' to 1, '이' to 2, '삼' to 3, '사' to 4,
        '오' to 5, '육' to 6, '륙' to 6, '칠' to 7, '팔' to 8, '구' to 9
    )
    private val UNIT = mapOf('십' to 10, '백' to 100, '천' to 1000)

    fun digitsOnly(s: String): String = s.filter { it.isDigit() || it == '+' }

    private fun isAsciiDigit(c: Char) = c in '0'..'9'

    /** "공일공 일이삼사 오육칠팔", "010-1234-5678", "천이백삼십사" → 숫자. 번호가 아니면 "" */
    fun parseNumber(text: String): String {
        var s = STRIP.replace(text, "").trim()
        s = LEADING.replace(s, "")
        val chunks = s.split(SPLIT).filter { it.isNotEmpty() }
        if (chunks.isEmpty()) return ""
        val out = StringBuilder()
        for (ch in chunks) {
            if (!ALLOWED.matches(ch)) return ""
            if (ch.any { it in UNIT }) {
                if (ch.any { isAsciiDigit(it) }) return ""
                val lead = ch.takeWhile { it == '공' || it == '영' || it == '빵' }.length
                var total = 0
                var cur = 0
                for (c in ch.substring(lead)) {
                    val d = DIGIT[c]
                    if (d != null) {
                        cur = d
                    } else {
                        total += (if (cur == 0) 1 else cur) * UNIT.getValue(c)
                        cur = 0
                    }
                }
                repeat(lead) { out.append('0') }
                out.append(total + cur)
            } else {
                for (c in ch) {
                    if (isAsciiDigit(c)) out.append(c) else out.append(DIGIT.getValue(c))
                }
            }
        }
        return if (out.length in 3..13) out.toString() else ""
    }

    fun format(num: String): String {
        val d = digitsOnly(num)
        return when {
            d.startsWith("02") && (d.length == 9 || d.length == 10) ->
                "02-" + d.substring(2, d.length - 4) + "-" + d.takeLast(4)
            d.length == 10 || d.length == 11 ->
                d.substring(0, 3) + "-" + d.substring(3, d.length - 4) + "-" + d.takeLast(4)
            d.length == 8 -> d.substring(0, 4) + "-" + d.substring(4)
            else -> d
        }
    }

    private fun norm(s: String) = s.replace(Regex("\\s+"), "").lowercase()

    private fun lev(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            prev = cur
        }
        return prev[b.length]
    }

    data class Contact(val name: String, val number: String)

    fun matchContacts(text: String, contacts: List<Contact>): List<Contact> {
        val raw = norm(text)
        val core = norm(STRIP.replace(text, ""))
        if (raw.isEmpty()) return emptyList()
        val scored = ArrayList<Pair<Int, Contact>>()
        for (c in contacts) {
            val nm = norm(c.name)
            if (nm.isEmpty()) continue
            val score = when {
                core == nm -> 0
                raw.contains(nm) -> 1
                core.isNotEmpty() && nm.contains(core) -> 2
                else -> {
                    val d = lev(core, nm)
                    if (d > maxOf(1, nm.length / 3)) continue
                    3 + d
                }
            }
            scored.add(score to c)
        }
        scored.sortWith(compareBy<Pair<Int, Contact>> { it.first }.thenByDescending { it.second.name.length })
        val seen = HashSet<String>()
        return scored.map { it.second }.filter { seen.add(digitsOnly(it.number)) }
    }
}
