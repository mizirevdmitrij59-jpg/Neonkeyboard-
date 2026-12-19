package com.example.neonkb

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

class NeonKeyboardService : InputMethodService() {

    // ====== Настройки внешнего вида (меняй тут) ======
    private val colorBg = Color.parseColor("#0B0B14")
    private val colorKey = Color.parseColor("#1A1A2E")
    private val colorKeyPressed = Color.parseColor("#2D2D52")
    private val colorAccent = Color.parseColor("#00E5FF")   // неон-циан
    private val colorAccent2 = Color.parseColor("#FF2BD6")  // неон-розовый
    private val colorText = Color.parseColor("#F2F2FF")
    private val keyHeightDp = 48
    private val cornerDp = 10
    // =================================================

    private val ru = listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю")
    private val en = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val digits = "1234567890"

    private var isRu = true
    private var shift = false
    private var caps = false
    private lateinit var root: LinearLayout
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreateInputView(): View {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colorBg)
            setPadding(dp(4), dp(6), dp(4), dp(8))
        }
        rebuild()
        return root
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rebuild() {
        root.removeAllViews()
        val letters = if (isRu) ru else en

        // Ряд цифр
        root.addView(row().apply { digits.forEach { addView(charKey(it.toString(), 1f)) } })

        // Ряды букв
        root.addView(row().apply { letters[0].forEach { addView(charKey(it.toString(), 1f)) } })
        root.addView(row().apply { letters[1].forEach { addView(charKey(it.toString(), 1f)) } })
        root.addView(row().apply {
            addView(actionKey(if (caps) "⇪" else "⇧", 1.5f, shift || caps) { toggleShift() })
            letters[2].forEach { addView(charKey(it.toString(), 1f)) }
            addView(actionKey("⌫", 1.5f, false, repeat = true) {
                currentInputConnection?.deleteSurroundingText(1, 0)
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
            addView(actionKey("⏎", 1.5f, true) { sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER) })
        })
    }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(keyHeightDp)
        ).apply { setMargins(0, dp(3), 0, dp(3)) }
    }

    private fun bg(accent: Boolean, accent2: Boolean): StateListDrawable {
        fun shape(fill: Int, stroke: Int) = GradientDrawable().apply {
            cornerRadius = dp(cornerDp).toFloat()
            setColor(fill)
            setStroke(dp(1), stroke)
        }
        val border = when {
            accent2 -> colorAccent2
            accent -> colorAccent
            else -> Color.parseColor("#2A2A44")
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), shape(colorKeyPressed, colorAccent))
            addState(intArrayOf(), shape(colorKey, border))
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
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight)
                .apply { setMargins(dp(2), 0, dp(2), 0) }
        }

    private fun charKey(c: String, weight: Float, raw: Boolean = false): TextView {
        val label = if (!raw && (shift || caps)) c.uppercase() else c
        return baseKey(label, weight, false, false).apply {
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                commit(label)
                if (shift && !caps) { shift = false; rebuild() }
            }
        }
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

    private fun toggleShift() {
        // нажатие: shift -> caps -> выкл
        when {
            !shift && !caps -> shift = true
            shift && !caps -> { shift = false; caps = true }
            else -> { shift = false; caps = false }
        }
        rebuild()
    }

    private fun commit(s: String) { currentInputConnection?.commitText(s, 1) }
}
