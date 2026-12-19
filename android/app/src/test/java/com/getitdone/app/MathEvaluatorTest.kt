package com.getitdone.app

import com.getitdone.app.data.CalcLineKind
import com.getitdone.app.data.MathEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class MathEvaluatorTest {

    @Test
    fun `basic arithmetic precedence and power`() {
        assertEquals(14.0, MathEvaluator.evaluateExpression("2 + 3 * 4"), 1e-9)
        assertEquals(512.0, MathEvaluator.evaluateExpression("2 ^ 3 ^ 2"), 1e-9)
        assertEquals(30.0, MathEvaluator.evaluateExpression("200 * 15%"), 1e-9)
        assertEquals(37.5, MathEvaluator.evaluateExpression("12,50 * 3"), 1e-9)
    }

    @Test
    fun `functions and constants work`() {
        assertEquals(9.0, MathEvaluator.evaluateExpression("sqrt(16) + max(2, 5)"), 1e-9)
        assertEquals(20.0, MathEvaluator.evaluateExpression("avg(10; 20; 30)"), 1e-9)
        assertEquals(3.14, MathEvaluator.evaluateExpression("round(pi, 2)"), 1e-9)
    }

    @Test
    fun `division by zero throws`() {
        assertThrows(IllegalArgumentException::class.java) {
            MathEvaluator.evaluateExpression("10 / 0")
        }
    }

    @Test
    fun `multiline notes variables total and url ignoring`() {
        val text = """
            miete = 850
            strom = 75,50
            miete + strom =
            https://example.com/?a=1&b=2
            total =
        """.trimIndent()

        val results = MathEvaluator.evaluateLines(text)
        assertEquals(4, results.size)
        assertEquals(CalcLineKind.ASSIGN, results[0].kind)
        assertEquals("925,5", results[2].formatted)
        assertEquals("925,5", results[3].formatted)
    }

    @Test
    fun `apply line results preserves urls and fills answers`() {
        val input = "2 + 3 =\n10,5 * 2 = 99\nhttps://example.com/?x=1"
        val expected = "2 + 3 = 5\n10,5 * 2 = 21\nhttps://example.com/?x=1"
        assertEquals(expected, MathEvaluator.applyLineResults(input))
    }

    @Test
    fun `quick input supports lines without equals`() {
        assertNull(MathEvaluator.evaluateQuickInput("   "))
        assertEquals("37,5", MathEvaluator.evaluateQuickInput("12,50 * 3")?.formatted)
        assertEquals("90", MathEvaluator.evaluateQuickInput("preis = 45\npreis * 2")?.formatted)
        assertEquals("40", MathEvaluator.evaluateQuickInput("10 + 5\n20 + 5\ntotal")?.formatted)
    }

    @Test
    fun `labeled lines work with helper variables and summe`() {
        val text = """
            mwst = 19%
            Miete: 850 =
            Strom: 75,50 =
            Einkauf (3x): 3 * 12,50 =
            Termin 14:30 =
            Steuer: 100 * mwst =
            Summe: summe =
        """.trimIndent()

        val results = MathEvaluator.evaluateLines(text)
        assertEquals(6, results.size)
        assertEquals("Miete: 850", results[1].expression)
        assertEquals("850", results[1].formatted)
        assertEquals("37,5", results[3].formatted)
        assertEquals("19", results[4].formatted)
        assertEquals("Summe: summe", results[5].expression)
        assertEquals("982", results[5].formatted)

        val applied = MathEvaluator.applyLineResults("Miete: 850 =\nEinkauf: 3 * 12,50 =\nsumme =")
        assertEquals("Miete: 850 = 850\nEinkauf: 3 * 12,50 = 37,5\nsumme = 887,5", applied)
        assertEquals("37,5", MathEvaluator.evaluateQuickInput("Einkauf: 3 * 12,50")?.formatted)
    }
}
