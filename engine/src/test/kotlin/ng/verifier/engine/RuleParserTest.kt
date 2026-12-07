package ng.verifier.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RuleParserTest {

    @Test
    fun parsesTheSampleRules() {
        val rs = RuleParser.parse(TestFixtures.RULES_TEXT)
        assertEquals("0.0.1-test", rs.version)
        assertEquals("2026-12-04", rs.date)
        assertEquals(2, rs.providers.size)
        val p = rs.providers[0]
        assertEquals("examplepay", p.id)
        assertEquals(listOf("examplepay", "example pay"), p.identify)
        assertEquals(3, p.anchors.size)
        assertEquals(0.25f, p.anchors[1].yMin, 0.0001f)
        assertEquals("^[0-9]{10,16}$", p.referenceRegex)
        assertTrue(p.enabled)
        assertEquals(false, RuleParser.parse("[provider]\nid = x\nname = X\nenabled = false").providers[0].enabled)
    }

    private fun expectError(text: String) {
        try {
            RuleParser.parse(text)
            fail("Expected a RuleFormatException")
        } catch (e: RuleFormatException) {
            assertTrue(e.message!!.isNotEmpty())
        }
    }

    @Test
    fun rejectsBadFiles() {
        expectError("this is not a rule")
        expectError("[provider]\nname = X")
        expectError("[provider]\nid = x\nname = X\nunknown_key = 1")
        expectError("[provider]\nid = x\nname = X\nanchor = Label | 0.1 0.2")
        expectError("[provider]\nid = x\nname = X\nreference_regex = [unclosed")
        expectError("[provider]\nid = x\nname = X\nidentify_min = many")
        expectError("id = outside any provider")
    }
}
