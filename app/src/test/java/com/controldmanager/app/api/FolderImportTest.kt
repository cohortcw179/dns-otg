package com.controldmanager.app.api

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FolderImportTest {
    @Test fun dashboardExportGetsNameWithoutChangingRulesOrOriginal() {
        val input = JSONObject("""{"group":{"group":"Example folder","action":{"status":1}},
            "rules":[{"PK":"example.org","action":{"do":3,"status":1,"via":"LAX"},"comment":"Example"}]}""")
        val payload = folderImportPayload(input)
        val folder = payload.getJSONObject("config")
        assertEquals("Example folder", folder.getString("name"))
        assertFalse(input.has("name"))
        assertSame(input.getJSONObject("group"), folder.getJSONObject("group"))
        assertSame(input.getJSONArray("rules"), folder.getJSONArray("rules"))
        assertEquals(1, payload.length())
    }

    @Test fun existingNameWins() {
        val input = JSONObject("""{"name":"Custom","group":{"group":"Original"}}""")
        assertEquals("Custom", folderImportPayload(input).getJSONObject("config").getString("name"))
    }

    @Test fun blankNameFallsBackAndMissingNamesAreNeverInvented() {
        val input = JSONObject("""{"name":"  ","group":{"group":"Backup"}}""")
        assertEquals("Backup", folderImportPayload(input).getJSONObject("config").getString("name"))
        val unnamed = JSONObject("""{"group":{"group":null},"rules":[]}""")
        assertFalse(folderImportPayload(unnamed).getJSONObject("config").has("name"))
    }
}
