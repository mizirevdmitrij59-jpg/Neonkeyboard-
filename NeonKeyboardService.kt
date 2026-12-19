package com.example.neonkb

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.text.InputType
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.TextView

class NeonKeyboardService : InputMethodService() {

    // ====== Настройки внешнего вида (меняй тут) ======
    private val colorAccent = Color.parseColor("#EBDDFF")   // светло-лавандовый (особые клавиши)
    private val colorAccent2 = Color.parseColor("#F8D7FF")  // светло-розовый (RU/EN)
    private val colorText = Color.parseColor("#FFFFFF")
    private val keyHeightDp = 48
    private val cornerDp = 10
    private val keyGapDp = 1        // расстояние между клавишами (0 = вплотную, 3 = как было)
    // =================================================

    private val ru = listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю")
    private val en = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val digits = "1234567890"

    private var isRu = true
    private var shift = false
    private var caps = false
    private lateinit var root: LinearLayout
    private val handler = Handler(Looper.getMainLooper())

    // ====== Подсказки слов ======
    private val sugViews = ArrayList<TextView>()
    private val learned = HashMap<String, Int>()
    private var noSuggest = false
    private var noCorrect = false
    private var lastFix: Triple<String, String, String>? = null
    private val prefs by lazy { getSharedPreferences("words", MODE_PRIVATE) }

    private val ruWords = ("привет пока спасибо пожалуйста здравствуйте здорово дела делаешь делать сделать " +
        "сегодня завтра вчера сейчас потом сразу всегда никогда иногда очень можно нужно надо хорошо плохо " +
        "ладно давай конечно наверное возможно почему потому чтобы если только тоже также еще уже даже снова " +
        "опять теперь тогда здесь туда сюда откуда куда зачем какой какая какие который которая которые " +
        "человек люди время день ночь утро вечер неделя месяц год жизнь работа дом семья друг друзья мама папа " +
        "брат сестра сын дочь жена муж ребенок дети город страна мир деньги вопрос ответ проблема решение " +
        "вместе вообще просто говорить сказать думать знать хотеть могу сможешь пойти идти ехать приехать " +
        "прийти приходи позвони позвонить напиши написать посмотреть смотреть слушать понимать понял понятно " +
        "помнить забыть любить люблю нравится спать купить продать взять дать открыть закрыть начать закончить " +
        "ждать подожди скоро быстро медленно долго рано поздно большой маленький новый старый красивый " +
        "интересный важный готов занят свободен телефон сообщение компьютер интернет игра музыка фильм магазин " +
        "школа университет встреча договорились получилось отлично прекрасно круто молодец извини извините " +
        "клавиатура приложение настройки смайлики картинка фотография видео").split(Regex("\\s+"))

    private val enWords = ("the be to of and in that have it for not on with he as you do at this but his by from " +
        "they we say her she or an will my one all would there their what so up out if about who get which go me " +
        "when make can like time no just him know take people into year your good some could them see other than " +
        "then now look only come over think also back after use two how our work first well way even new want " +
        "because any these give day most hello hey thanks thank please sorry okay maybe today tomorrow yesterday " +
        "tonight morning evening night week month where why while should before never always still really great " +
        "right little very much many every again another between both through during without message phone call " +
        "love home friend friends family keyboard problem question answer world money").split(Regex("\\s+"))

    override fun onCreateInputView(): View {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rootBackground()
            clipChildren = false
            clipToPadding = false
            setPadding(dp(3), dp(4), dp(3), dp(6))
        }
        learned.clear()
        prefs.all.forEach { (k, v) -> if (v is Int) learned[k] = v }
        rebuild()
        return root
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rebuild() {
        root.removeAllViews()
        letterKeys.clear()
        root.addView(suggestionBar())
        val letters = if (isRu) ru else en

        // Ряд цифр
        root.addView(row().apply { digits.forEach { addView(charKey(it.toString(), 1f)) } })

        // Ряды букв
        root.addView(row().apply { letters[0].forEach { addView(charKey(it.toString(), 1f, letter = true)) } })
        root.addView(row().apply { letters[1].forEach { addView(charKey(it.toString(), 1f, letter = true)) } })
        root.addView(row().apply {
            addView(actionKey(if (caps) "⇪" else "⇧", 1.5f, shift || caps) { toggleShift() })
            letters[2].forEach { addView(charKey(it.toString(), 1f, letter = true)) }
            addView(actionKey("⌫", 1.5f, false, repeat = true) {
                if (!undoAutoCorrect()) currentInputConnection?.deleteSurroundingText(1, 0)
                updateSuggestions()
            })
        })

        // Нижний ряд
        root.addView(row().apply {
            addView(actionKey(if (isRu) "RU" else "EN", 1.3f, true, accent2 = true) {
                isRu = !isRu; rebuild()
            })
            addView(charKey(",", 1f, raw = true))
            addView(actionKey("", 4f, false) { commit(" ") }.also { it.text = if (isRu) "Русский" else "English"; it.alpha = 0.7f })
            addView(charKey(".", 1f, raw = true))
            addView(actionKey("⏎", 1.5f, true) {
                lastFix = null; learnLastWord(); sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER); updateSuggestions()
            })
        })
        updateSuggestions()
    }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        clipChildren = false
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(keyHeightDp)
        ).apply { setMargins(0, dp(keyGapDp), 0, dp(keyGapDp)) }
    }

    // Фиолетовый фон со светящимися пятнами, чтобы стекло было видно
    private fun rootBackground(): Drawable {
        val base = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.parseColor("#6D28D9"), Color.parseColor("#4C1D95"), Color.parseColor("#2E1065"))
        )
        fun glow(cx: Float, cy: Float, rgb: String) = GradientDrawable().apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = dp(260).toFloat()
            setGradientCenter(cx, cy)
            colors = intArrayOf(Color.parseColor("#99$rgb"), Color.parseColor("#00$rgb"))
        }
        return LayerDrawable(arrayOf(base, glow(0.12f, 0.2f, "C084FC"), glow(0.92f, 0.9f, "F0ABFC")))
    }

    // Клавиша в стиле liquid glass: полупрозрачная заливка, блик сверху, светлая рамка
    private fun bg(accent: Boolean, accent2: Boolean): StateListDrawable {
        val r = dp(cornerDp).toFloat()
        fun glass(top: String, bottom: String, stroke: String): Drawable {
            val base = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor(top), Color.parseColor(bottom))
            ).apply {
                cornerRadius = r
                setStroke(dp(1), Color.parseColor(stroke))
            }
            val gloss = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#59FFFFFF"), Color.parseColor("#00FFFFFF"))
            ).apply { cornerRadius = r - dp(2) }
            return LayerDrawable(arrayOf(base, gloss)).apply {
                setLayerInset(1, dp(2), dp(2), dp(2), dp(keyHeightDp) / 2)
            }
        }
        val normal = when {
            accent2 -> glass("#66F5D0FE", "#33E879F9", "#99FAE8FF")
            accent -> glass("#66DDD6FE", "#33A78BFA", "#99EDE9FE")
            else -> glass("#47FFFFFF", "#1AFFFFFF", "#66FFFFFF")
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), glass("#8CFFFFFF", "#4DFFFFFF", "#E6FFFFFF"))
            addState(intArrayOf(), normal)
        }
    }

    private fun baseKey(label: String, weight: Float, accent: Boolean, accent2: Boolean) =
        TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (accent2) colorAccent2 else if (accent) colorAccent else colorText)
            background = bg(accent, accent2)
            isClickable = true
            setOnTouchListener { v, e -> animatePress(v, e.action); false }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight)
                .apply { setMargins(dp(keyGapDp), 0, dp(keyGapDp), 0) }
        }

    // ====== Предугадывание следующей буквы (как на iPhone) ======
    private val letterKeys = ArrayList<Pair<TextView, String>>()

    private fun charKey(c: String, weight: Float, raw: Boolean = false, letter: Boolean = false): TextView {
        val label = if (!raw && (shift || caps)) c.uppercase() else c
        val key = baseKey(label, weight, false, false)
        if (letter) letterKeys.add(Pair(key, label))
        key.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    animatePress(v, e.action)
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    animatePress(v, e.action)
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    var out = label
                    if (letter) {
                        val hit = pickLetter(e.rawX, e.rawY)
                        if (hit != null) {
                            out = hit.second
                            if (hit.first !== v) flash(hit.first)
                        }
                    }
                    commit(out)
                    if (shift && !caps) { shift = false; rebuild() }
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    animatePress(v, e.action)
                }
            }
            true
        }
        return key
    }

    private fun flash(v: View) {
        v.isPressed = true
        animatePress(v, MotionEvent.ACTION_DOWN)
        handler.postDelayed({
            v.isPressed = false
            animatePress(v, MotionEvent.ACTION_UP)
        }, 90)
    }

    // Вероятности следующей буквы по словарю и по тому, что ты часто пишешь
    private fun nextLetterProbs(p: String): Map<Char, Float> {
        if (p.isEmpty()) return emptyMap()
        val counts = HashMap<Char, Float>()
        var total = 0f
        fun add(word: String, w: Float) {
            if (word.length > p.length && word.startsWith(p)) {
                val ch = word[p.length]
                counts[ch] = (counts[ch] ?: 0f) + w
                total += w
            }
        }
        (if (isRu) ruWords else enWords).forEach { add(it, 1f) }
        learned.forEach { (w, n) -> add(w, minOf(n, 5).toFloat()) }
        if (total == 0f) return emptyMap()
        return counts.mapValues { it.value / total }
    }

    // Выбирает клавишу с учётом места касания и вероятности буквы
    private fun pickLetter(rawX: Float, rawY: Float): Pair<TextView, String>? {
        if (noSuggest || noCorrect || letterKeys.isEmpty()) return null
        val probs = nextLetterProbs(currentWord().lowercase())
        var best: Pair<TextView, String>? = null
        var bestScore = -1e9f
        val loc = IntArray(2)
        for (k in letterKeys) {
            val v = k.first
            if (v.width == 0 || v.height == 0) continue
            v.getLocationOnScreen(loc)
            val dx = (rawX - (loc[0] + v.width / 2f)) / v.width
            val dy = (rawY - (loc[1] + v.height / 2f)) / v.height
            val d2 = dx * dx + dy * dy
            if (d2 > 1.6f) continue
            val prior = (probs[k.second.lowercase()[0]] ?: 0f) + 0.1f
            val score = 0.5f * kotlin.math.ln(prior) - 2f * d2
            if (score > bestScore) { bestScore = score; best = k }
        }
        return best
    }

    private fun actionKey(
        label: String, weight: Float, accent: Boolean,
        accent2: Boolean = false, repeat: Boolean = false, onClick: () -> Unit
    ): TextView {
        val v = baseKey(label, weight, accent, accent2)
        if (repeat) {
            val r = object : Runnable {
                override fun run() { onClick(); handler.postDelayed(this, 50) }
            }
            v.setOnTouchListener { view, e ->
                animatePress(view, e.action)
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        view.isPressed = true
                        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        onClick(); handler.postDelayed(r, 400)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        view.isPressed = false; handler.removeCallbacks(r)
                    }
                }
                true
            }
        } else {
            v.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick()
            }
        }
        return v
    }

    private val easeOut = PathInterpolator(0.2f, 0f, 0f, 1f)   // плавное замедление
    private val easeSoft = PathInterpolator(0.25f, 0.8f, 0.25f, 1f)

    private val popScale = 1.15f   // насколько клавиша увеличивается при нажатии

    private fun animatePress(v: View, action: Int) {
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                v.animate().cancel()
                v.translationZ = dp(10).toFloat()
                (v.parent as? View)?.translationZ = dp(10).toFloat()   // чтобы клавиша была поверх соседей
                v.animate().scaleX(popScale).scaleY(popScale).alpha(1f)
                    .setDuration(110).setInterpolator(easeOut).start()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.animate().cancel()
                v.animate().scaleX(1f).scaleY(1f).alpha(1f)
                    .setDuration(320).setInterpolator(easeSoft)
                    .withEndAction { lowerIfIdle(v) }.start()
            }
        }
    }

    private fun lowerIfIdle(v: View) {
        if (v.scaleX <= 1.001f) v.translationZ = 0f
        val row = v.parent as? ViewGroup ?: return
        for (i in 0 until row.childCount) if (row.getChildAt(i).scaleX > 1.001f) return
        row.translationZ = 0f
    }

    private fun toggleShift() {
        // нажатие: shift -> caps -> выкл
        when {
            !shift && !caps -> shift = true
            shift && !caps -> { shift = false; caps = true }
            else -> { shift = false; caps = false }
        }
        rebuild()
    }

    private fun commit(s: String) {
        lastFix = null
        val boundary = s == " " || s == "." || s == ","
        val fix = if (boundary) tryAutoCorrect() else null
        if (boundary && fix == null) learnLastWord()
        currentInputConnection?.commitText(s, 1)
        if (fix != null) lastFix = Triple(fix.first, fix.second, s)
        updateSuggestions()
    }

    // ====== Автоисправление ======
    private fun matchCase(w: String, s: String): String {
        val allUpper = w.length > 1 && w.all { it.isUpperCase() }
        return when {
            allUpper -> s.uppercase()
            w[0].isUpperCase() -> s.replaceFirstChar { c -> c.uppercase() }
            else -> s
        }
    }

    // true, если w - опечатка слова d (одна замена, перестановка, лишняя или пропущенная буква).
    // Окончания (последние 2 буквы) не трогаем, чтобы не портить формы слов.
    private fun isTypoOf(w: String, d: String): Boolean {
        val n = w.length
        val m = d.length
        if (n < 4 || kotlin.math.abs(n - m) > 1) return false
        var i = 0
        while (i < n && i < m && w[i] == d[i]) i++
        if (i >= n - 2 && i >= m - 2) return false
        return when {
            n == m -> w.substring(i + 1) == d.substring(i + 1) ||
                    (w[i] == d[i + 1] && w[i + 1] == d[i] && w.substring(i + 2) == d.substring(i + 2))
            n == m + 1 -> w.substring(i + 1) == d.substring(i)
            else -> w.substring(i) == d.substring(i + 1)
        }
    }

    private fun tryAutoCorrect(): Pair<String, String>? {
        if (noSuggest || noCorrect) return null
        val ic = currentInputConnection ?: return null
        val before = ic.getTextBeforeCursor(41, 0)?.toString() ?: return null
        var i = before.length
        while (i > 0 && before[i - 1].isLetter()) i--
        val w = before.substring(i)
        if (w.length < 4 || w.length >= 40) return null
        if (i > 0 && !before[i - 1].isWhitespace() && before[i - 1] !in "([\"«'—") return null
        val p = w.lowercase()
        val ru = p.all { it in 'а'..'я' || it == 'ё' }
        val en = p.all { it in 'a'..'z' }
        if (!ru && !en) return null
        val dict = if (ru) ruWords else enWords
        if (p in dict || learned.containsKey(p)) return null
        val matches = LinkedHashSet<String>()
        learned.entries.filter { it.value >= 2 && isTypoOf(p, it.key) }.forEach { matches.add(it.key) }
        dict.forEach { if (isTypoOf(p, it)) matches.add(it) }
        if (matches.size != 1) return null
        val fixed = matchCase(w, matches.first())
        ic.deleteSurroundingText(w.length, 0)
        ic.commitText(fixed, 1)
        learn(matches.first())
        return Pair(w, fixed)
    }

    // Backspace сразу после автоисправления возвращает слово как было
    private fun undoAutoCorrect(): Boolean {
        val (orig, fixed, b) = lastFix ?: return false
        lastFix = null
        val ic = currentInputConnection ?: return false
        val tail = fixed + b
        if (ic.getTextBeforeCursor(tail.length, 0)?.toString() != tail) return false
        ic.deleteSurroundingText(tail.length, 0)
        ic.commitText(orig, 1)
        val lo = orig.lowercase()
        val n = maxOf(2, learned[lo] ?: 0)
        learned[lo] = n
        prefs.edit().putInt(lo, n).apply()
        updateSuggestions()
        return true
    }

    // ====== Подсказки: логика ======
    private fun suggestionBar(): LinearLayout {
        sugViews.clear()
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.clipChildren = false
        bar.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40))
        for (i in 0 until 3) {
            val tv = TextView(this)
            tv.gravity = Gravity.CENTER
            tv.textSize = 17f
            tv.setTextColor(colorAccent)
            tv.maxLines = 1
            tv.ellipsize = TextUtils.TruncateAt.END
            tv.isClickable = true
            tv.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            tv.setOnTouchListener { v, e -> animatePress(v, e.action); false }
            tv.setOnClickListener { pickSuggestion((it as TextView).text.toString()) }
            sugViews.add(tv)
            bar.addView(tv)
            if (i < 2) {
                val d = View(this)
                d.setBackgroundColor(Color.parseColor("#40FFFFFF"))
                d.layoutParams = LinearLayout.LayoutParams(dp(1), dp(20)).apply { gravity = Gravity.CENTER_VERTICAL }
                bar.addView(d)
            }
        }
        return bar
    }

    private fun currentWord(): String {
        val before = currentInputConnection?.getTextBeforeCursor(40, 0)?.toString() ?: return ""
        var i = before.length
        while (i > 0 && before[i - 1].isLetter()) i--
        return before.substring(i)
    }

    private fun updateSuggestions() {
        if (sugViews.isEmpty()) return
        val w = if (noSuggest) "" else currentWord()
        val list = if (w.isNotEmpty()) suggest(w) else emptyList()
        sugViews.forEachIndexed { i, tv -> tv.text = list.getOrNull(i) ?: "" }
    }

    private fun suggest(w: String): List<String> {
        val p = w.lowercase()
        val res = LinkedHashSet<String>()
        learned.entries
            .filter { it.value >= 2 && it.key.startsWith(p) && it.key != p }
            .sortedByDescending { it.value }
            .forEach { res.add(it.key) }
        val ruLetter = p[0] in 'а'..'я' || p[0] == 'ё'
        (if (ruLetter) ruWords else enWords)
            .filter { it.startsWith(p) && it != p }
            .forEach { res.add(it) }
        val allUpper = w.length > 1 && w.all { it.isUpperCase() }
        val upperFirst = w[0].isUpperCase()
        return res.take(3).map {
            when {
                allUpper -> it.uppercase()
                upperFirst -> it.replaceFirstChar { c -> c.uppercase() }
                else -> it
            }
        }
    }

    private fun pickSuggestion(s: String) {
        if (s.isEmpty()) return
        lastFix = null
        val ic = currentInputConnection ?: return
        val w = currentWord()
        ic.deleteSurroundingText(w.length, 0)
        ic.commitText("$s ", 1)
        learn(s.lowercase())
        updateSuggestions()
    }

    private fun learn(word: String) {
        if (noSuggest || word.length < 2) return
        val n = (learned[word] ?: 0) + 1
        learned[word] = n
        prefs.edit().putInt(word, n).apply()
    }

    private fun learnLastWord() {
        val w = currentWord()
        if (w.isNotEmpty()) learn(w.lowercase())
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val t = info?.inputType ?: 0
        val cls = t and InputType.TYPE_MASK_CLASS
        val v = t and InputType.TYPE_MASK_VARIATION
        noSuggest = (cls == InputType.TYPE_CLASS_TEXT && (
                v == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)) ||
                (cls == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        noCorrect = cls != InputType.TYPE_CLASS_TEXT ||
                v == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                v == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                v == InputType.TYPE_TEXT_VARIATION_URI ||
                (t and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0
        lastFix = null
        if (::root.isInitialized) updateSuggestions()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (::root.isInitialized) updateSuggestions()
    }
}
