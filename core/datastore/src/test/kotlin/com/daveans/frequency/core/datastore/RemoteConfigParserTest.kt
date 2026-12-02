package com.daveans.frequency.core.datastore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RemoteConfigParserTest {

    @Test
    fun `published config file parses and matches the built-in defaults`() {
        // Unit tests run from the module folder.
        val file = File("../../site/remote-config/v1.json")
        assertTrue("Missing ${file.absolutePath}", file.exists())
        val config = RemoteConfigParser.parse(file.readText(), fallback = RemoteConfig(minAppVersionCode = -99))
        assertEquals(RemoteConfig.SCHEMA_VERSION, config.schemaVersion)
        assertEquals(RemoteConfig.DEFAULT_CLIENT_ORDER, config.streamClientOrder)
        assertTrue(config.features.readComments)
    }

    @Test
    fun `broken json falls back`() {
        assertEquals(RemoteConfig.Default, RemoteConfigParser.parse("{ not json"))
    }

    @Test
    fun `unknown schema version falls back`() {
        assertEquals(RemoteConfig.Default, RemoteConfigParser.parse("""{"schemaVersion": 2}"""))
    }

    @Test
    fun `unknown keys are ignored and bad client names dropped`() {
        val config = RemoteConfigParser.parse(
            """{"schemaVersion":1,"somethingNew":true,"streamClientOrder":["IOS","ios; drop","IOS","WEB"]}""",
        )
        assertEquals(listOf("IOS", "WEB"), config.streamClientOrder)
    }

    @Test
    fun `an over-long message is dropped`() {
        val long = "x".repeat(RemoteConfig.MAX_MESSAGE_LENGTH + 1)
        val config = RemoteConfigParser.parse(
            """{"schemaVersion":1,"message":{"id":"a","text":"$long"}}""",
        )
        assertNull(config.message)
    }

    @Test
    fun `features can be switched off remotely`() {
        val config = RemoteConfigParser.parse(
            """{"schemaVersion":1,"features":{"postComments":false},"message":{"id":"p1","text":"Playback is down","kind":"playback"}}""",
        )
        assertEquals(false, config.features.postComments)
        assertEquals(true, config.features.readComments)
        assertEquals(RemoteConfig.Message.Kind.Playback, config.message?.kind)
    }
}
