package com.deadshot.ai.core.mcp

import org.json.JSONObject
import org.junit.Assert.assertThrows
import org.junit.Test

class McpToolSchemaValidatorTest {
    private fun schema() = JSONObject(
        """{
          "type":"object",
          "properties":{
            "query":{"type":"string","minLength":1,"maxLength":120},
            "limit":{"type":"integer","minimum":1,"maximum":25},
            "includeArchived":{"type":"boolean"}
          },
          "required":["query"],
          "additionalProperties":false
        }"""
    )

    @Test
    fun acceptsOnlySchemaConformingArguments() {
        McpToolSchemaValidator.validate(
            schema(),
            JSONObject("""{"query":"channel analytics","limit":10,"includeArchived":false}""")
        )
    }

    @Test
    fun rejectsMissingRequiredProperty() {
        assertThrows(IllegalArgumentException::class.java) {
            McpToolSchemaValidator.validate(schema(), JSONObject("""{"limit":10}"""))
        }
    }

    @Test
    fun rejectsUnknownPropertyWhenAdditionalPropertiesIsFalse() {
        assertThrows(IllegalArgumentException::class.java) {
            McpToolSchemaValidator.validate(
                schema(),
                JSONObject("""{"query":"hello","forcePublish":true}""")
            )
        }
    }

    @Test
    fun rejectsWrongPrimitiveType() {
        assertThrows(IllegalArgumentException::class.java) {
            McpToolSchemaValidator.validate(
                schema(),
                JSONObject("""{"query":"hello","limit":"ten"}""")
            )
        }
    }

    @Test
    fun rejectsValuesOutsideDeclaredRanges() {
        assertThrows(IllegalArgumentException::class.java) {
            McpToolSchemaValidator.validate(
                schema(),
                JSONObject("""{"query":"","limit":500}""")
            )
        }
    }

    @Test
    fun rejectsRemoteSchemaReferencesAndCompositions() {
        assertThrows(IllegalArgumentException::class.java) {
            McpToolSchemaValidator.validate(
                JSONObject("""{"type":"object","${'),
                JSONObject()
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            McpToolSchemaValidator.validate(
                JSONObject("""{"type":"string","oneOf":[{"type":"string"}]}"""),
                JSONObject("""{"value":"hello"}""")
            )
        }
    }
}
}ref":"https://example.com/schema.json"}"""),
                JSONObject()
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            McpToolSchemaValidator.validate(
                JSONObject("""{"type":"string","oneOf":[{"type":"string"}]}"""),
                JSONObject("""{"value":"hello"}""")
            )
        }
    }
}
