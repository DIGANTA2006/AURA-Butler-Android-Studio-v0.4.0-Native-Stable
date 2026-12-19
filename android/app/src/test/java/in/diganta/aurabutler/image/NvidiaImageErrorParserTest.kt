package `in`.diganta.aurabutler.image

import org.junit.Assert.assertTrue
import org.junit.Test

class NvidiaImageErrorParserTest {
    @Test
    fun turnsPydanticValidationDetailsIntoReadableText() {
        val payload = """{"detail":[
            {"type":"greater_than_equal","loc":["body","cfg_scale"],"msg":"Input should be greater than or equal to 1","input":0,"ctx":{"ge":1}},
            {"type":"extra_forbidden","loc":["body","mode"],"msg":"Extra inputs are not permitted","input":"Image Generation"}
        ]}"""

        val message = NvidiaImageErrorParser.describeValidation(payload)
        assertTrue(message.contains("cfg_scale: Input should be greater than or equal to 1"))
        assertTrue(message.contains("mode: Extra inputs are not permitted"))
        assertTrue(!message.contains("{"))
    }

    @Test
    fun givesSafeFallbackForUnrecognizedPayload() {
        assertTrue(NvidiaImageErrorParser.describeValidation("not-json").contains("HTTP 422"))
    }
}
