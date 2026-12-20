package com.example.neonkb

import android.content.ClipboardManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.abs

// Словарь: words - слова по убыванию частоты, первые freqCount - частые
private class WordDict(val words: List<String>, val freqCount: Int) {
    val set = HashSet<String>(words)
}

class NeonKeyboardService : InputMethodService() {

    // ====== Настройки внешнего вида (меняй тут) ======
    private val keyHeightDp = 48
    private val cornerDp = 10
    private val keyGapDp = 1        // расстояние между клавишами (0 = вплотную, 3 = пошире)
    private val popScale = 1.15f    // насколько клавиша увеличивается при нажатии
    // =================================================

    // Цветовая тема (меняется кнопкой с палитрой на клавиатуре)
    private var hue = 270f
    private var sat = 0.78f
    private val colorText = Color.WHITE
    private val colorAccent: Int get() = hsv(hue, sat * 0.2f, 1f)
    private val colorAccent2: Int get() = hsv(hue + 40f, sat * 0.2f, 1f)

    private val presets = listOf(
        Triple("Фиолет", 270f, 0.78f), Triple("Синий", 215f, 0.80f),
        Triple("Бирюза", 185f, 0.80f), Triple("Зелёный", 140f, 0.70f),
        Triple("Оранж", 25f, 0.85f), Triple("Красный", 355f, 0.80f),
        Triple("Розовый", 320f, 0.70f), Triple("Графит", 270f, 0.08f)
    )

    private val ru = listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю")
    private val en = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val digits = "1234567890"
    private val sym1 = listOf("+-×÷=/%^()", "@#\$&*!?:;\"", "'_<>[]{}")
    private val sym2 = listOf("~|\\`€£¥₽°±", "©®™§¶•…√∞≈", "≠≤≥π☺♥№")
    private var symPage = 0   // 0 = буквы, 1 и 2 = символы

    private var isRu = true
    private var shift = false
    private var caps = false
    private var showPalette = false
    private var showClip = false
    private var showEmoji = false
    private var emojiCat = 1
    private val recentEmoji = ArrayList<String>()
    private val epref by lazy { getSharedPreferences("emoji", MODE_PRIVATE) }
    private val emojiTabs = listOf("🕘", "😀", "👍", "❤️", "🐶", "🍕", "⚽")
    private val emojiCats: List<List<String>> = listOf(
        ("😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 😉 😊 😇 🥰 😍 🤩 😘 😗 😚 😙 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 🤥 " +
            "😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🤧 🥵 🥶 🥴 😵 🤯 🤠 🥳 😎 🤓 🧐 😕 😟 🙁 😮 😯 😲 😳 🥺 😦 😧 😨 😰 😥 😢 😭 😱 " +
            "😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 💀 💩 🤡 👻 👽 🤖").split(" "),
        ("👍 👎 👌 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ ✋ 🤚 🖐 🖖 👋 🤝 🙏 ✍️ 💪 👏 🙌 👐 🤲 🤜 🤛 ✊ 👊 👀 👅 👄 💋 🧠 🦴 👂 👃 " +
            "👶 👦 👧 👨 👩 👴 👵 🙋 🙆 🙅 🤷 🤦 💃 🕺 🏃 🚶").split(" "),
        ("❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 ✨ ⭐ 🌟 💫 ⚡ 🔥 💥 💢 💯 ✅ ❌ ❓ ❗ ⚠️ 🚫 ♻️ ➕ ➖ ➗ ✖️ 💲 " +
            "▶️ ⏸ ⏩ 🔔 🔕 🎵 🎶 💤 💭 💬 🗯 ♠️ ♥️ ♦️ ♣️").split(" "),
        ("🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🙈 🙉 🙊 🐔 🐧 🐦 🐤 🦆 🦅 🦉 🦇 🐺 🐗 🐴 🦄 🐝 🐛 🦋 🐌 🐞 🐜 🐢 🐍 " +
            "🐙 🦑 🦀 🐠 🐟 🐬 🐳 🐋 🦈 🐊 🐘 🦒 🐑 🐐 🌸 🌹 🌻 🌼 🌷 🌲 🌳 🌴 🍀 🍁").split(" "),
        ("🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🍒 🍑 🍍 🥝 🍅 🥑 🍆 🥕 🌽 🥔 🍞 🧀 🥚 🍳 🥞 🥓 🍗 🍔 🍟 🌭 🍕 🌮 🌯 🍝 🍜 🍣 🍤 " +
            "🍦 🍰 🎂 🍫 🍬 🍭 🍩 🍪 ☕ 🍵 🍺 🍻 🥂 🍷 🥃 🍸 🥤").split(" "),
        ("⚽ 🏀 🏈 ⚾ 🎾 🏐 🏉 🎱 🏓 🥊 🎮 🎯 🎲 🎸 🎹 🎤 🎧 🎬 🚗 🚕 🚌 🚓 🚑 🚒 🚲 ✈️ 🚀 🚁 ⛵ 🚢 🏠 🏢 🏫 🏥 🏝 🏔 🌍 🌙 " +
            "☀️ ⛅ ☁️ 🌧 ❄️ 🌈 🎉 🎊 🎁 🎈 🏆 🥇 📱 💻 ⌚ 📷 💡 🔑 💰 💳 📌 ✏️ 📚").split(" ")
    )
    private val clips = ArrayList<String>()
    private val cpref by lazy { getSharedPreferences("clips", MODE_PRIVATE) }
    private lateinit var root: LinearLayout
    private val handler = Handler(Looper.getMainLooper())

    // ====== Подсказки слов ======
    private val sugViews = ArrayList<TextView>()
    private val learned = HashMap<String, Int>()
    private val bigrams = HashMap<String, Int>()
    private var noSuggest = false
    private var noCorrect = false
    private var lastFix: Triple<String, String, String>? = null
    private val prefs by lazy { getSharedPreferences("words", MODE_PRIVATE) }
    private val bprefs by lazy { getSharedPreferences("bigrams", MODE_PRIVATE) }
    private val spref by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    // Запасной небольшой словарь (используется, если файлы словарей не найдены)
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
        "клавиатура приложение настройки картинка фотография видео").split(Regex("\\s+"))

    private val enWords = ("the be to of and in that have it for not on with he as you do at this but his by from " +
        "they we say her she or an will my one all would there their what so up out if about who get which go me " +
        "when make can like time no just him know take people into year your good some could them see other than " +
        "then now look only come over think also back after use two how our work first well way even new want " +
        "because any these give day most hello hey thanks thank please sorry okay maybe today tomorrow yesterday " +
        "tonight morning evening night week month where why while should before never always still really great " +
        "right little very much many every again another between both through during without message phone call " +
        "love home friend friends family keyboard problem question answer world money").split(Regex("\\s+"))

    private fun loadDict(asset: String, builtin: List<String>, allFreq: Boolean): WordDict {
        val list = ArrayList<String>(builtin)
        val seen = HashSet<String>(builtin)
        try {
            assets.open(asset).bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val w = line.trim()
                    if (w.isNotEmpty() && seen.add(w)) list.add(w)
                }
            }
        } catch (e: Exception) {
            // файла словаря нет - работаем на запасном
        }
        return WordDict(list, if (allFreq) list.size else builtin.size)
    }

    private val ruDict by lazy { loadDict("words_ru.txt", ruWords, true) }
    private val enDict by lazy { loadDict("words_en.txt", enWords, false) }
    private val curDict: WordDict get() = if (isRu) ruDict else enDict

    override fun onCreate() {
        super.onCreate()
        loadClips()
        recentEmoji.clear()
        (epref.getString("recent", "") ?: "").split(" ").filter { it.isNotEmpty() }.forEach { recentEmoji.add(it) }
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            cm.addPrimaryClipChangedListener { readClip() }
        } catch (e: Exception) {
            // без слушателя буфер всё равно читается при открытии клавиатуры
        }
    }

    override fun onCreateInputView(): View {
        hue = spref.getFloat("hue", 270f)
        sat = spref.getFloat("sat", 0.78f)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(dp(3), dp(4), dp(3), dp(6))
        }
        learned.clear()
        prefs.all.forEach { (k, v) -> if (v is Int) learned[k] = v }
        bigrams.clear()
        bprefs.all.forEach { (k, v) -> if (v is Int) bigrams[k] = v }
        rebuild()
        return root
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun hsv(h: Float, s: Float, v: Float, a: Int = 255): Int =
        Color.HSVToColor(a, floatArrayOf(((h % 360f) + 360f) % 360f, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f)))

    private fun white(a: Int) = Color.argb(a, 255, 255, 255)

    private fun saveTheme() {
        spref.edit().putFloat("hue", hue).putFloat("sat", sat).apply()
    }

    private fun rebuild() {
        root.removeAllViews()
        letterKeys.clear()
        root.background = rootBackground()
        if (showEmoji) {
            sugViews.clear()
            buildEmoji()
            return
        }
        if (showClip) {
            sugViews.clear()
            buildClipboard()
            return
        }
        if (showPalette) {
            sugViews.clear()
            buildPalette()
            return
        }
        root.addView(suggestionBar())
        val isLetters = symPage == 0
        val letters = when (symPage) { 1 -> sym1; 2 -> sym2; else -> if (isRu) ru else en }

        // Ряд цифр
        root.addView(row().apply { digits.forEach { addView(charKey(it.toString(), 1f)) } })

        // Ряды букв или символов
        root.addView(row().apply {
            letters[0].forEach { addView(charKey(it.toString(), 1f, raw = !isLetters, letter = isLetters)) }
        })
        root.addView(row().apply {
            letters[1].forEach { addView(charKey(it.toString(), 1f, raw = !isLetters, letter = isLetters)) }
        })
        root.addView(row().apply {
            if (isLetters) {
                addView(actionKey(if (caps) "⇪" else "⇧", 1.5f, shift || caps) { toggleShift() })
            } else {
                addView(actionKey(if (symPage == 1) "2/2" else "1/2", 1.5f, true) {
                    symPage = if (symPage == 1) 2 else 1; rebuild()
                })
            }
            letters[2].forEach { addView(charKey(it.toString(), 1f, raw = !isLetters, letter = isLetters)) }
            addView(actionKey("⌫", 1.5f, false, repeat = true) {
                if (!undoAutoCorrect()) sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                updateSuggestions()
            })
        })

        // Нижний ряд
        root.addView(row().apply {
            addView(actionKey(if (isLetters) "?123" else (if (isRu) "АБВ" else "ABC"), 1.2f, true) {
                symPage = if (symPage == 0) 1 else 0; rebuild()
            })
            addView(actionKey("😀", 1f, false) { showEmoji = true; rebuild() })
            addView(actionKey(if (isRu) "RU" else "EN", 1f, true, accent2 = true) {
                isRu = !isRu; rebuild()
            })
            addView(charKey(",", 1f, raw = true))
            addView(actionKey("", 3f, false) { commit(" ") }.also { it.text = if (isRu) "Русский" else "English"; it.alpha = 0.7f })
            addView(charKey(".", 1f, raw = true))
            addView(actionKey("⏎", 1.4f, true) {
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

    // ====== Палитра: выбор цвета клавиатуры ======
    private fun buildPalette() {
        root.addView(TextView(this).apply {
            text = "Цвет клавиатуры"
            gravity = Gravity.CENTER
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorText)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40))
        })
        // Предпросмотр клавиш
        root.addView(row().apply {
            addView(baseKey("А", 1f, false, false))
            addView(baseKey("Б", 1f, false, false))
            addView(baseKey("В", 1f, false, false))
            addView(baseKey("⇧", 1.2f, true, false))
            addView(baseKey("RU", 1.2f, true, true))
            addView(baseKey("⏎", 1.2f, true, false))
        })
        // Готовые цвета
        root.addView(row().apply { presets.take(4).forEach { addView(chip(it.first, it.second, it.third)) } })
        root.addView(row().apply { presets.drop(4).forEach { addView(chip(it.first, it.second, it.third)) } })
        // Ползунок оттенка
        root.addView(row().apply {
            gravity = Gravity.CENTER_VERTICAL
            val label = TextView(context).apply {
                text = "Оттенок"
                textSize = 14f
                setTextColor(colorText)
                setPadding(dp(10), 0, dp(6), 0)
            }
            addView(label)
            val bar = SeekBar(context).apply {
                max = 360
                progress = hue.toInt()
                thumbTintList = ColorStateList.valueOf(Color.WHITE)
                progressTintList = ColorStateList.valueOf(Color.WHITE)
                progressBackgroundTintList = ColorStateList.valueOf(white(0x66))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        hue = p.toFloat()
                        if (sat < 0.3f) sat = 0.78f
                        saveTheme()
                        root.background = rootBackground()
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {
                        handler.post { if (showPalette) rebuild() }
                    }
                })
            }
            addView(bar)
        })
        // Кнопки
        root.addView(row().apply {
            addView(actionKey("Сбросить", 1f, false) {
                hue = 270f; sat = 0.78f; saveTheme(); rebuild()
            })
            addView(actionKey("Готово", 1f, true) {
                showPalette = false; rebuild()
            })
        })
    }

    private fun chip(name: String, h: Float, s: Float): TextView {
        val selected = abs(h - hue) < 1f && abs(s - sat) < 0.01f
        val dark = s < 0.3f
        val tv = TextView(this)
        tv.text = name
        tv.gravity = Gravity.CENTER
        tv.textSize = 14f
        tv.typeface = Typeface.DEFAULT_BOLD
        tv.setTextColor(Color.WHITE)
        tv.isClickable = true
        tv.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(hsv(h, s, if (dark) 0.45f else 0.85f), hsv(h, s + 0.1f, if (dark) 0.15f else 0.40f))
        ).apply {
            cornerRadius = dp(cornerDp).toFloat()
            setStroke(dp(if (selected) 3 else 1), if (selected) Color.WHITE else white(0x99))
        }
        tv.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            .apply { setMargins(dp(3), 0, dp(3), 0) }
        tv.setOnTouchListener { v, e -> animatePress(v, e.action); false }
        tv.setOnClickListener {
            hue = h; sat = s; saveTheme(); rebuild()
        }
        return tv
    }

    // Фон с цветным свечением, чтобы стекло было видно
    private fun rootBackground(): Drawable {
        val dark = sat < 0.3f
        val base = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                hsv(hue, sat, if (dark) 0.42f else 0.82f),
                hsv(hue, sat + 0.05f, if (dark) 0.26f else 0.56f),
                hsv(hue, sat + 0.10f, if (dark) 0.14f else 0.33f)
            )
        )
        fun glow(cx: Float, cy: Float, color: Int) = GradientDrawable().apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = dp(260).toFloat()
            setGradientCenter(cx, cy)
            colors = intArrayOf(color, color and 0x00FFFFFF)
        }
        return LayerDrawable(
            arrayOf(
                base,
                glow(0.12f, 0.2f, hsv(hue - 20f, sat * 0.6f, 1f, 0x99)),
                glow(0.92f, 0.9f, hsv(hue + 40f, sat * 0.6f, 1f, 0x80))
            )
        )
    }

    // Клавиша в стиле liquid glass: полупрозрачная заливка, блик сверху, светлая рамка
    private fun bg(accent: Boolean, accent2: Boolean): StateListDrawable {
        val r = dp(cornerDp).toFloat()
        fun glass(top: Int, bottom: Int, stroke: Int): Drawable {
            val base = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)
            ).apply {
                cornerRadius = r
                setStroke(dp(1), stroke)
            }
            val gloss = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(white(0x59), white(0x00))
            ).apply { cornerRadius = r - dp(2) }
            return LayerDrawable(arrayOf(base, gloss)).apply {
                setLayerInset(1, dp(2), dp(2), dp(2), dp(keyHeightDp) / 2)
            }
        }
        val normal = when {
            accent2 -> glass(hsv(hue + 40f, sat * 0.35f, 1f, 0x66), hsv(hue + 40f, sat * 0.6f, 1f, 0x33), hsv(hue + 40f, sat * 0.2f, 1f, 0x99))
            accent -> glass(hsv(hue, sat * 0.35f, 1f, 0x66), hsv(hue, sat * 0.6f, 1f, 0x33), hsv(hue, sat * 0.2f, 1f, 0x99))
            else -> glass(white(0x47), white(0x1A), white(0x66))
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), glass(white(0x8C), white(0x4D), white(0xE6)))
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
        val d = curDict
        for ((i, word) in d.words.withIndex()) add(word, if (i < d.freqCount) 1f else 0.25f)
        learned.forEach { (w, n) -> add(w, minOf(n, 5).toFloat()) }
        if (total == 0f) return emptyMap()
        return counts.mapValues { it.value / total }
    }

    // Выбирает клавишу с учётом места касания и вероятности буквы
    private fun pickLetter(rawX: Float, rawY: Float): Pair<TextView, String>? {
        if (noSuggest || noCorrect || letterKeys.isEmpty()) return null
        val probs = nextLetterProbs(context().first.lowercase())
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

    private val easeOut = PathInterpolator(0.2f, 0f, 0f, 1f)
    private val easeSoft = PathInterpolator(0.25f, 0.8f, 0.25f, 1f)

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
        val boundary = s.length == 1 && s[0] in " .,!?;:)"
        val fix = if (boundary) tryAutoCorrect() else null
        if (boundary && fix == null) learnLastWord()
        currentInputConnection?.commitText(s, 1)
        if (fix != null) lastFix = Triple(fix.first, fix.second, s)
        updateSuggestions()
    }

    // ====== Контекст: текущее слово и предыдущее слово ======
    private fun prevWord(t: String, wordStart: Int): String {
        var k = wordStart
        if (k == 0 || !t[k - 1].isWhitespace()) return ""
        while (k > 0 && t[k - 1].isWhitespace()) k--
        var s = k
        while (s > 0 && t[s - 1].isLetter()) s--
        return t.substring(s, k).lowercase()
    }

    // (текущее слово, предыдущее слово)
    private fun context(): Pair<String, String> {
        val t = currentInputConnection?.getTextBeforeCursor(80, 0)?.toString() ?: return Pair("", "")
        var i = t.length
        while (i > 0 && t[i - 1].isLetter()) i--
        return Pair(t.substring(i), prevWord(t, i))
    }

    // ====== Подсказки ======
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
            val d = View(this)
            d.setBackgroundColor(white(0x40))
            d.layoutParams = LinearLayout.LayoutParams(dp(1), dp(20)).apply { gravity = Gravity.CENTER_VERTICAL }
            bar.addView(d)
        }
        bar.addView(barButton("📋") { showClip = true; rebuild() })
        bar.addView(barButton("🎨") { showPalette = true; rebuild() })
        return bar
    }

    private fun barButton(emoji: String, onClick: () -> Unit): TextView {
        val b = TextView(this)
        b.text = emoji
        b.gravity = Gravity.CENTER
        b.textSize = 19f
        b.isClickable = true
        b.layoutParams = LinearLayout.LayoutParams(dp(44), LinearLayout.LayoutParams.MATCH_PARENT)
        b.setOnTouchListener { v, e -> animatePress(v, e.action); false }
        b.setOnClickListener { onClick() }
        return b
    }

    // ====== Смайлы ======
    private fun addRecent(e: String) {
        recentEmoji.remove(e)
        recentEmoji.add(0, e)
        while (recentEmoji.size > 24) recentEmoji.removeAt(recentEmoji.size - 1)
        epref.edit().putString("recent", recentEmoji.joinToString(" ")).apply()
    }

    private fun buildEmoji() {
        // Вкладки категорий
        val tabs = LinearLayout(this)
        tabs.orientation = LinearLayout.HORIZONTAL
        tabs.clipChildren = false
        tabs.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40))
        emojiTabs.forEachIndexed { i, label ->
            val t = TextView(this)
            t.text = label
            t.gravity = Gravity.CENTER
            t.textSize = 19f
            t.isClickable = true
            t.alpha = if (i == emojiCat) 1f else 0.55f
            if (i == emojiCat) {
                t.background = GradientDrawable().apply {
                    cornerRadius = dp(cornerDp).toFloat()
                    setColor(white(0x40))
                }
            }
            t.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            t.setOnTouchListener { v, e -> animatePress(v, e.action); false }
            t.setOnClickListener { emojiCat = i; rebuild() }
            tabs.addView(t)
        }
        root.addView(tabs)

        // Сетка смайлов
        val items: List<String> = if (emojiCat == 0) recentEmoji.toList() else emojiCats[emojiCat - 1]
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        if (items.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "Здесь будут смайлы, которые ты используешь чаще всего."
                gravity = Gravity.CENTER
                textSize = 15f
                setTextColor(colorAccent)
                setPadding(dp(12), dp(36), dp(12), dp(36))
            })
        }
        for (chunk in items.chunked(8)) {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46))
            for (e in chunk) {
                val tv = TextView(this)
                tv.text = e
                tv.gravity = Gravity.CENTER
                tv.textSize = 26f
                tv.isClickable = true
                tv.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                tv.setOnTouchListener { v, ev -> animatePress(v, ev.action); false }
                tv.setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    currentInputConnection?.commitText(e, 1)
                    addRecent(e)
                }
                r.addView(tv)
            }
            for (k in chunk.size until 8) {
                val sp = View(this)
                sp.layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                r.addView(sp)
            }
            list.addView(r)
        }
        val scroll = ScrollView(this)
        scroll.isVerticalScrollBarEnabled = false
        scroll.clipChildren = false
        scroll.addView(list)
        scroll.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp((keyHeightDp + 2 * keyGapDp) * 4)
        )
        root.addView(scroll)

        // Нижний ряд
        root.addView(row().apply {
            addView(actionKey(if (isRu) "АБВ" else "ABC", 1.5f, true) { showEmoji = false; rebuild() })
            addView(actionKey("", 4f, false) { currentInputConnection?.commitText(" ", 1) }
                .also { it.text = if (isRu) "Русский" else "English"; it.alpha = 0.7f })
            addView(actionKey("⌫", 1.5f, false, repeat = true) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) })
        })
    }

    // ====== Буфер обмена ======
    private fun saveClips() {
        cpref.edit().putString("items", clips.joinToString("\u001F")).apply()
    }

    private fun loadClips() {
        clips.clear()
        val s = cpref.getString("items", "") ?: ""
        if (s.isNotEmpty()) s.split("\u001F").filter { it.isNotEmpty() }.forEach { clips.add(it) }
    }

    // Запоминает то, что сейчас скопировано (пароли из менеджеров паролей с пометкой "sensitive" пропускаем)
    private fun readClip() {
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            val c = cm.primaryClip ?: return
            if (c.itemCount == 0) return
            if (c.description?.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true) return
            val t = c.getItemAt(0).coerceToText(this)?.toString()?.trim() ?: return
            if (t.isEmpty() || t.length > 2000) return
            if (clips.firstOrNull() == t) return
            clips.remove(t)
            clips.add(0, t)
            while (clips.size > 30) clips.removeAt(clips.size - 1)
            saveClips()
        } catch (e: Exception) {
            // нет доступа к буферу - пропускаем
        }
    }

    private fun clipItem(c: String): TextView {
        val tv = TextView(this)
        tv.text = c.replace('\n', ' ')
        tv.textSize = 15f
        tv.setTextColor(colorText)
        tv.maxLines = 2
        tv.ellipsize = TextUtils.TruncateAt.END
        tv.gravity = Gravity.CENTER_VERTICAL
        tv.minHeight = dp(keyHeightDp - 4)
        tv.setPadding(dp(14), dp(8), dp(14), dp(8))
        tv.background = bg(false, false)
        tv.isClickable = true
        tv.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(dp(2), dp(keyGapDp + 1), dp(2), dp(keyGapDp + 1)) }
        tv.setOnClickListener {
            currentInputConnection?.commitText(c, 1)
            showClip = false
            rebuild()
        }
        tv.setOnLongClickListener {
            clips.remove(c)
            saveClips()
            rebuild()
            true
        }
        return tv
    }

    private fun buildClipboard() {
        root.addView(TextView(this).apply {
            text = "Буфер обмена: нажми, чтобы вставить, удерживай, чтобы удалить"
            gravity = Gravity.CENTER
            textSize = 13f
            maxLines = 2
            setTextColor(colorText)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40))
        })
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        if (clips.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "Пока пусто. Скопируй текст, и он появится здесь."
                gravity = Gravity.CENTER
                textSize = 15f
                setTextColor(colorAccent)
                setPadding(dp(12), dp(36), dp(12), dp(36))
            })
        }
        for (c in clips.toList()) list.addView(clipItem(c))
        val scroll = ScrollView(this)
        scroll.isVerticalScrollBarEnabled = false
        scroll.addView(list)
        scroll.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp((keyHeightDp + 2 * keyGapDp) * 4)
        )
        root.addView(scroll)
        root.addView(row().apply {
            addView(actionKey("Очистить", 1f, false) { clips.clear(); saveClips(); rebuild() })
            addView(actionKey("Назад", 1f, true) { showClip = false; rebuild() })
        })
    }

    private fun updateSuggestions() {
        if (sugViews.isEmpty()) return
        val list: List<String> = if (noSuggest) {
            emptyList()
        } else {
            val (w, prev) = context()
            if (w.isNotEmpty()) suggest(w) else nextWords(prev)
        }
        sugViews.forEachIndexed { i, tv -> tv.text = list.getOrNull(i) ?: "" }
    }

    private fun matchCase(w: String, s: String): String {
        val allUpper = w.length > 1 && w.all { it.isUpperCase() }
        return when {
            allUpper -> s.uppercase()
            w[0].isUpperCase() -> s.replaceFirstChar { c -> c.uppercase() }
            else -> s
        }
    }

    // Подсказки: исправление опечатки, продолжение слова, продолжение с опечаткой
    private fun suggest(w: String): List<String> {
        val p = w.lowercase()
        val d = if (p[0] in 'а'..'я' || p[0] == 'ё') ruDict else enDict
        val res = LinkedHashSet<String>()

        // 1. Если такого слова нет, предлагаем исправления (одна опечатка)
        val known = p in d.set || learned.containsKey(p)
        if (!known && p.length >= 4) {
            var found = 0
            learned.entries
                .filter { it.value >= 2 && isTypoOf(p, it.key, false) }
                .sortedByDescending { it.value }
                .forEach { if (found < 2) { res.add(it.key); found++ } }
            for (x in d.words) {
                if (found >= 2) break
                if (kotlin.math.abs(x.length - p.length) <= 1 && isTypoOf(p, x, false) && res.add(x)) found++
            }
        }

        // 2. Слова, которые начинаются с введённого
        learned.entries
            .filter { it.value >= 2 && it.key.length > p.length && it.key.startsWith(p) }
            .sortedByDescending { it.value }
            .forEach { if (res.size < 3) res.add(it.key) }
        if (res.size < 3) {
            for (x in d.words) {
                if (x.length > p.length && x.startsWith(p)) {
                    res.add(x)
                    if (res.size >= 3) break
                }
            }
        }

        // 3. Слова, которые начинаются почти так же (опечатка внутри начатого слова)
        if (res.size < 3 && p.length >= 4) {
            for (x in d.words) {
                if (x.length < p.length - 1 || x.length > p.length + 6) continue
                if (x[0] != p[0] && x[1] != p[1]) continue
                var ok = false
                for (len in (p.length - 1)..(p.length + 1)) {
                    if (len <= x.length && isTypoOf(p, x.substring(0, len), false)) { ok = true; break }
                }
                if (ok && res.add(x) && res.size >= 3) break
            }
        }
        return res.take(3).map { matchCase(w, it) }
    }

    // Слова, которые часто идут после предыдущего слова (когда новое слово ещё не начато)
    private fun nextWords(prev: String): List<String> {
        val res = LinkedHashSet<String>()
        if (prev.isNotEmpty()) {
            val pre = "$prev "
            bigrams.entries
                .filter { it.key.startsWith(pre) }
                .sortedByDescending { it.value }
                .take(3)
                .forEach { res.add(it.key.substring(pre.length)) }
        } else {
            val starters = if (isRu) listOf("я", "привет", "как") else listOf("I", "hello", "how")
            starters.forEach { res.add(it) }
        }
        return res.take(3).toList()
    }

    private fun pickSuggestion(s: String) {
        if (s.isEmpty()) return
        lastFix = null
        val ic = currentInputConnection ?: return
        val (w, prev) = context()
        ic.deleteSurroundingText(w.length, 0)
        ic.commitText("$s ", 1)
        learn(s.lowercase())
        learnPair(prev, s.lowercase())
        updateSuggestions()
    }

    private fun learn(word: String) {
        if (noSuggest || word.length < 2) return
        val n = (learned[word] ?: 0) + 1
        learned[word] = n
        prefs.edit().putInt(word, n).apply()
    }

    private fun learnPair(prev: String, word: String) {
        if (noSuggest || prev.isEmpty() || word.length < 2) return
        val key = "$prev $word"
        val n = (bigrams[key] ?: 0) + 1
        bigrams[key] = n
        bprefs.edit().putInt(key, n).apply()
    }

    private fun learnLastWord() {
        if (noSuggest) return
        val (w, prev) = context()
        if (w.length >= 2) {
            learn(w.lowercase())
            learnPair(prev, w.lowercase())
        }
    }

    // ====== Автоисправление ======
    // true, если w - опечатка слова d (одна замена, перестановка, лишняя или пропущенная буква).
    // guard: не трогать последние 2 буквы (для русского, чтобы не портить окончания).
    private fun isTypoOf(w: String, d: String, guard: Boolean): Boolean {
        val n = w.length
        val m = d.length
        if (n < 4 || w == d || kotlin.math.abs(n - m) > 1) return false
        var i = 0
        while (i < n && i < m && w[i] == d[i]) i++
        if (guard && i >= n - 2 && i >= m - 2) return false
        return when {
            n == m -> w.substring(i + 1) == d.substring(i + 1) ||
                    (i + 1 < n && w[i] == d[i + 1] && w[i + 1] == d[i] && w.substring(i + 2) == d.substring(i + 2))
            n == m + 1 -> w.substring(i + 1) == d.substring(i)
            else -> w.substring(i) == d.substring(i + 1)
        }
    }

    private fun tryAutoCorrect(): Pair<String, String>? {
        if (noSuggest || noCorrect) return null
        val ic = currentInputConnection ?: return null
        val t = ic.getTextBeforeCursor(41, 0)?.toString() ?: return null
        var i = t.length
        while (i > 0 && t[i - 1].isLetter()) i--
        val w = t.substring(i)
        if (w.length < 4 || w.length >= 40) return null
        if (i > 0 && !t[i - 1].isWhitespace() && t[i - 1] !in "([\"«'—") return null
        // Имена с заглавной (не в начале предложения) не трогаем
        if (w[0].isUpperCase() && !w.all { it.isUpperCase() }) {
            var j = i
            while (j > 0 && t[j - 1].isWhitespace()) j--
            val atStart = j == 0 || t[j - 1] in ".!?…" || t.substring(j, i).contains('\n')
            if (!atStart) return null
        }
        val p = w.lowercase()
        val ruWord = p.all { it in 'а'..'я' || it == 'ё' }
        val enWord = p.all { it in 'a'..'z' }
        if (!ruWord && !enWord) return null
        val d = if (ruWord) ruDict else enDict
        if (p in d.set || learned.containsKey(p)) return null

        val fromLearned = learned.entries
            .filter { it.value >= 2 && isTypoOf(p, it.key, ruWord) }
            .sortedByDescending { it.value }
            .map { it.key }
        val freqM = ArrayList<String>()
        val restM = ArrayList<String>()
        for ((idx, x) in d.words.withIndex()) {
            if (isTypoOf(p, x, ruWord)) {
                if (idx < d.freqCount) freqM.add(x) else restM.add(x)
            }
        }
        val pick: String = when {
            fromLearned.isNotEmpty() -> fromLearned.first()
            freqM.size == 1 -> freqM.first()
            freqM.isEmpty() && restM.size == 1 -> restM.first()
            else -> return null
        }
        val (_, prev) = context()
        val fixed = matchCase(w, pick)
        ic.deleteSurroundingText(w.length, 0)
        ic.commitText(fixed, 1)
        learn(pick)
        learnPair(prev, pick)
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
        readClip()
        if (::root.isInitialized) {
            if (showPalette || showClip || showEmoji || symPage != 0) {
                showPalette = false; showClip = false; showEmoji = false; symPage = 0; rebuild()
            } else updateSuggestions()
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (::root.isInitialized) updateSuggestions()
    }
}
