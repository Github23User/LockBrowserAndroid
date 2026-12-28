package com.example.calcplus

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

@SuppressLint("ViewConstructor")
class CalculatorView(context: Context, private val vault: Vault,
                     private val unlock: () -> Unit, private val fingerprint: () -> Unit) : LinearLayout(context) {
    private val hint = TextView(context)
    private val display = TextView(context)
    private var entry = ""
    private var stored: Double? = null
    private var op: String? = null
    private var first: String? = null
    private var changing = 0   // 0 no, 1 current code, 2 new code

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.BLACK)
        setPadding(24, 24, 24, 24)
        hint.gravity = Gravity.END
        display.gravity = Gravity.END or Gravity.BOTTOM
        display.setTextColor(Color.WHITE)
        display.textSize = 48f
        display.maxLines = 1
        addView(hint)
        addView(display, LayoutParams(-1, 0, 1.5f))
        listOf("C ± % ÷", "7 8 9 ×", "4 5 6 −", "1 2 3 +", "0 . =").forEach { row ->
            val line = LinearLayout(context)
            row.split(" ").forEach { key ->
                val b = Button(context)
                b.text = key
                b.textSize = 26f
                b.setOnClickListener { press(key) }
                if (key == "=") b.setOnLongClickListener { if (vault.isSet && changing == 0) fingerprint(); true }
                line.addView(b, LayoutParams(0, -1, 1f))
            }
            addView(line, LayoutParams(-1, 0, 1f))
        }
        reset()
    }

    fun reset() {
        entry = ""; stored = null; op = null; first = null; changing = 0
        display.text = "0"
        hint.text = if (vault.isSet) " " else "Set code: 6+ digits, then ="
    }

    fun startChange() {
        reset()
        changing = 1
        hint.text = "Current code, then ="
    }

    private val current get() = if (entry.isNotEmpty()) entry.toDoubleOrNull() ?: 0.0 else stored ?: 0.0

    private fun press(key: String) {
        when {
            key[0].isDigit() || key == "." -> {
                if (entry.length >= 15 || (key == "." && "." in entry)) return
                if (entry.isEmpty() && op == null) stored = null
                entry += key
                val shown = entry.trimStart('0')
                display.text = if (shown.isEmpty() || shown.startsWith(".")) "0$shown" else shown
            }
            key == "C" && changing > 0 -> { reset(); unlock() }
            key == "C" -> { entry = ""; stored = null; op = null; display.text = "0" }
            key == "±" || key == "%" -> {
                val v = current * if (key == "±") -1.0 else 0.01
                if (op == null) { stored = v; entry = "" } else entry = v.toString()
                show(v)
            }
            key == "=" -> {
                if (!vault.isSet || changing == 2) return setUp()
                if (changing == 1) {
                    if (vault.check(entry)) { changing = 2; hint.text = "New code, then =" }
                    else hint.text = "Wrong code"
                    entry = ""; display.text = "0"
                    return
                }
                if (op == null && entry.length >= 6 && entry.all { it.isDigit() } && vault.check(entry)) unlock()
                else calculate()
            }
            else -> {
                if (op != null && entry.isNotEmpty()) calculate()
                stored = current; op = key; entry = ""
            }
        }
    }

    private fun calculate() {
        val a = stored
        if (a == null || op == null) { stored = current; entry = ""; return }
        val b = if (entry.isEmpty()) a else current
        val result = when (op) { "+" -> a + b; "−" -> a - b; "×" -> a * b; else -> a / b }
        stored = result; op = null; entry = ""
        show(result)
    }

    private fun show(v: Double) {
        display.text = if (!v.isFinite()) "Error"
            else java.math.BigDecimal(v).round(java.math.MathContext(10)).stripTrailingZeros().toString()
    }

    private fun setUp() {
        val code = entry
        entry = ""; display.text = "0"
        if (first != null) {
            if (code == first) { vault.set(code); reset(); unlock() }
            else { first = null; hint.text = "No match. Set code again" }
        } else if (code.length >= 6 && code.all { it.isDigit() }) {
            first = code; hint.text = "Repeat code, then ="
        } else hint.text = "Use 6+ digits"
    }
}
