package com.daveans.frequency

import com.daveans.frequency.feature.settings.ReleaseNote
import com.daveans.frequency.feature.settings.ReleaseNoteKind

/**
 * Reads CHANGELOG.md: a "## 0.1.61" heading for each version, newest first, and under it one line
 * per change, "- New: …", "- Improved: …" or "- Fixed: …". A GitHub release's text is the same
 * lines without the heading (.github/workflows/ci.yml › Publish GitHub Release).
 */
object Changelog {
    private const val VERSION = "## "

    /** What changed after [current], up to and including [latest]. */
    fun between(changelog: String, current: String, latest: String): List<ReleaseNote> {
        var wanted = false
        return changelog.lines().mapNotNull { line ->
            if (line.startsWith(VERSION)) {
                val version = line.removePrefix(VERSION).trim()
                wanted = UpdateClient.isNewer(version, current) && !UpdateClient.isNewer(version, latest)
                null
            } else {
                note(line).takeIf { wanted }
            }
        }
    }

    /** The changes in one release's text. */
    fun notes(text: String): List<ReleaseNote> = text.lines().mapNotNull(::note)

    /** "- Fixed: Covers stay visible offline" as a note; null for any other line. */
    private fun note(line: String): ReleaseNote? {
        val kind = ReleaseNoteKind.entries.firstOrNull { line.startsWith("- ${it.name}: ") } ?: return null
        return ReleaseNote(kind, line.substringAfter(": ").trim())
    }
}
