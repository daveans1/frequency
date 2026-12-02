package com.daveans.frequency.core.innertube

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * Small helpers for walking YouTube's deeply nested JSON without a class per renderer.
 * Every step is null-safe, so a missing field gives null instead of a crash, and parsers
 * can skip one odd item instead of failing a whole page.
 */

/** Follows a path of object keys (String) and array indexes (Int). */
internal fun JsonElement?.at(vararg path: Any): JsonElement? {
    var current: JsonElement? = this
    for (step in path) {
        current = when {
            current == null || current is JsonNull -> return null
            step is String && current is JsonObject -> current[step]
            step is Int && current is JsonArray -> current.getOrNull(step)
            else -> return null
        }
    }
    return current.takeUnless { it is JsonNull }
}

internal val JsonElement?.obj: JsonObject? get() = this as? JsonObject
internal val JsonElement?.arr: JsonArray? get() = this as? JsonArray
internal val JsonElement?.str: String? get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
internal val JsonElement?.long: Long? get() = (this as? JsonPrimitive)?.content?.toLongOrNull()
internal val JsonElement?.double: Double? get() = (this as? JsonPrimitive)?.content?.toDoubleOrNull()
internal val JsonElement?.bool: Boolean? get() = (this as? JsonPrimitive)?.content?.toBooleanStrictOrNull()

/** The objects of an array, skipping anything that isn't an object. */
internal val JsonElement?.objects: List<JsonObject> get() = arr?.mapNotNull { it as? JsonObject }.orEmpty()

/** Joins the text of a `runs` array, or reads `simpleText`. */
internal fun JsonElement?.text(): String? {
    val o = obj ?: return null
    o["simpleText"].str?.let { return it }
    val runs = o["runs"].objects
    if (runs.isEmpty()) return null
    return runs.joinToString("") { it["text"].str.orEmpty() }
}

/** Finds the first object with [key] anywhere below this element (depth-first). */
internal fun JsonElement?.findFirst(key: String): JsonElement? {
    when (this) {
        is JsonObject -> {
            this[key]?.let { return it }
            for (value in values) value.findFirst(key)?.let { return it }
        }
        is JsonArray -> for (value in this) value.findFirst(key)?.let { return it }
        else -> {}
    }
    return null
}

/** Collects every value stored under [key] anywhere below this element. */
internal fun JsonElement?.findAll(key: String, into: MutableList<JsonElement> = mutableListOf()): List<JsonElement> {
    when (this) {
        is JsonObject -> for ((k, v) in this) {
            if (k == key) into += v
            v.findAll(key, into)
        }
        is JsonArray -> for (v in this) v.findAll(key, into)
        else -> {}
    }
    return into
}

/** Picks the largest thumbnail URL from a `thumbnails` array. */
internal fun JsonElement?.bestThumbnail(): String? =
    objects.maxByOrNull { (it["width"].long ?: 0L) }?.get("url").str

/** "3:45" or "1:02:03" to milliseconds. */
internal fun parseDurationMs(text: String?): Long? {
    if (text.isNullOrBlank()) return null
    val parts = text.trim().split(':')
    if (parts.size !in 2..3) return null
    var seconds = 0L
    for (part in parts) seconds = seconds * 60 + (part.toLongOrNull() ?: return null)
    return seconds * 1000
}
