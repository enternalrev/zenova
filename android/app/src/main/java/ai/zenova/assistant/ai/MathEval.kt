package ai.zenova.assistant.ai

/** Small safe arithmetic evaluator (no scripting, no eval). Supports + - * / % ^ ( ) and sqrt/sin/cos/tan/log/abs. */
object MathEval {
    fun evaluate(input: String): Double? {
        val src = input.lowercase()
            .replace("×", "*").replace("÷", "/").replace("−", "-")
            .replace("plus", "+").replace("minus", "-").replace("times", "*").replace("multiplied by", "*")
            .replace("divided by", "/").replace("percent of", "% of")
            .replace(",", "")
        return try {
            val p = Parser(src)
            val v = p.expr()
            p.skipSpace()
            if (p.pos != src.length) null else v
        } catch (_: Exception) {
            null
        }
    }

    fun format(v: Double): String =
        if (v == Math.floor(v) && !v.isInfinite() && Math.abs(v) < 1e15) v.toLong().toString()
        else String.format("%.6f", v).trimEnd('0').trimEnd('.')

    private class Parser(val s: String) {
        var pos = 0
        fun skipSpace() { while (pos < s.length && s[pos].isWhitespace()) pos++ }
        fun peek(): Char? { skipSpace(); return if (pos < s.length) s[pos] else null }
        fun consume(c: Char): Boolean { skipSpace(); if (pos < s.length && s[pos] == c) { pos++; return true }; return false }
        fun expr(): Double {
            var v = term()
            while (true) {
                when (peek()) {
                    '+' -> { pos++; v += term() }
                    '-' -> { pos++; v -= term() }
                    else -> return v
                }
            }
        }
        fun term(): Double {
            var v = power()
            while (true) {
                when (peek()) {
                    '*' -> { pos++; v *= power() }
                    '/' -> { pos++; v /= power() }
                    '%' -> { pos++; v %= power() }
                    else -> return v
                }
            }
        }
        fun power(): Double {
            val base = unary()
            if (peek() == '^') { pos++; return Math.pow(base, power()) }
            return base
        }
        fun unary(): Double {
            when (peek()) {
                '-' -> { pos++; return -unary() }
                '+' -> { pos++; return unary() }
            }
            return primary()
        }
        fun primary(): Double {
            skipSpace()
            if (consume('(')) {
                val v = expr()
                if (!consume(')')) throw IllegalArgumentException("missing )")
                return v
            }
            if (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) {
                val start = pos
                while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
                return s.substring(start, pos).toDouble()
            }
            if (pos < s.length && s[pos].isLetter()) {
                val start = pos
                while (pos < s.length && s[pos].isLetter()) pos++
                val name = s.substring(start, pos)
                if (name == "pi") return Math.PI
                if (name == "e") return Math.E
                if (name == "sqrt" || name == "sin" || name == "cos" || name == "tan" || name == "log" || name == "abs") {
                    val arg = if (consume('(')) { val v = expr(); if (!consume(')')) throw IllegalArgumentException("missing )"); v } else unary()
                    return when (name) {
                        "sqrt" -> Math.sqrt(arg)
                        "sin" -> Math.sin(Math.toRadians(arg))
                        "cos" -> Math.cos(Math.toRadians(arg))
                        "tan" -> Math.tan(Math.toRadians(arg))
                        "log" -> Math.log10(arg)
                        else -> Math.abs(arg)
                    }
                }
            }
            throw IllegalArgumentException("bad token at $pos")
        }
    }
}
