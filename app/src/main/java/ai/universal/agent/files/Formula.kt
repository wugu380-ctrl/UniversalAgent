package ai.universal.agent.files

/** A deliberately small, bounded subset of TeX. Unsupported expressions retain their source. */
internal sealed interface Formula {
    data class Row(val parts: List<Formula>) : Formula
    data class Text(val value: String) : Formula
    data class Script(val top: Boolean, val content: Formula) : Formula
    data class Root(val content: Formula) : Formula
    data class Fraction(val numerator: Formula, val denominator: Formula) : Formula
}

internal class FormulaParser private constructor(private val source: String) {
    private var at = 0

    private fun row(depth: Int): Formula.Row {
        val parts = mutableListOf<Formula>()
        while (at < source.length && source[at] != '}') {
            if (source[at].isWhitespace()) {
                at++
                continue
            }
            parts += atom(depth)
        }
        require(parts.isNotEmpty())
        return Formula.Row(parts)
    }

    private fun atom(depth: Int): Formula {
        require(depth < 10 && at < source.length)
        return when (val token = source[at++]) {
            '{' -> row(depth + 1).also { require(at < source.length && source[at++] == '}') }
            '}', '$', '\u0060', '&', '\n' -> error("Invalid math")
            '^', '_' -> Formula.Script(token == '^', atom(depth + 1))
            '\\' -> {
                val start = at
                while (at < source.length && source[at].isLetter()) at++
                if (at == start && at < source.length) at++
                when (val command = source.substring(start, at)) {
                    "sqrt" -> {
                        require(source.getOrNull(at) == '{')
                        Formula.Root(atom(depth + 1))
                    }
                    "frac", "dfrac", "tfrac" -> Formula.Fraction(atom(depth + 1), atom(depth + 1))
                    else -> Formula.Text(symbols.getValue(command))
                }
            }
            else -> {
                require(!token.isSurrogate())
                Formula.Text(token.toString())
            }
        }
    }

    companion object {
        private val symbols = mapOf(
            "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε",
            "theta" to "θ", "lambda" to "λ", "mu" to "μ", "pi" to "π", "rho" to "ρ", "sigma" to "σ",
            "tau" to "τ", "phi" to "φ", "chi" to "χ", "omega" to "ω", "Delta" to "Δ", "Sigma" to "Σ",
            "Omega" to "Ω", "times" to "×", "cdot" to "·", "div" to "÷", "pm" to "±",
            "le" to "≤", "leq" to "≤", "ge" to "≥", "geq" to "≥", "ne" to "≠", "neq" to "≠",
            "approx" to "≈", "infty" to "∞", "to" to "→", "rightarrow" to "→", "in" to "∈",
            "sum" to "∑", "int" to "∫", "partial" to "∂", "nabla" to "∇", "circ" to "°",
            "sin" to "sin ", "cos" to "cos ", "tan" to "tan ", "ln" to "ln ", "log" to "log ",
            "lim" to "lim ", "%" to "%", "," to " ", "quad" to " ", "left" to "", "right" to ""
        )

        fun parse(text: String): Formula? {
            if (text.length !in 1..180) return null
            return runCatching {
                val parser = FormulaParser(text)
                val result = parser.row(0)
                require(parser.at == text.length)
                result
            }.getOrNull()
        }
    }
}
