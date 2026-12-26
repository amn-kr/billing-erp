package billingo.app.ui.print

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Changing the shop's print choices (the web's Settings › Print & invoice). The server keeps them as one
 * object, so a change is made on the saved object itself: what the phone doesn't know stays as it was.
 */
object PrintEdits {
    /** the colours of the printed lines and headings, by the web's names; ink on paper, not colours of the app */
    val COLOURS = listOf("Grey" to "#6b7280", "Ink" to "#151b2e", "Blue" to "#1d4ed8", "Green" to "#047857", "Maroon" to "#9f1239", "Purple" to "#6d28d9")
    val COPIES = listOf("orig", "dup", "trip")

    private fun words(l: List<String>) = JsonArray(l.map(::JsonPrimitive))

    /** Shows or hides a part of the page. */
    fun show(o: PrintOpts, part: String, on: Boolean): Pair<String, JsonElement> = "hide" to words(o.hide.filter { it != part } + if (on) emptyList() else listOf(part))

    /** The amount in words can be off in two places: on turns both on, off turns the main one off. */
    fun inWords(o: PrintOpts) = o.words && "words" !in o.hide
    fun setInWords(o: PrintOpts, on: Boolean): Array<Pair<String, JsonElement>> =
        if (on) arrayOf("words" to JsonPrimitive(true), show(o, "words", true)) else arrayOf("words" to JsonPrimitive(false))

    /** Moves a part one place up (-1) or down (1) in its list, "top" or "bot". */
    fun move(o: PrintOpts, list: String, i: Int, by: Int): Pair<String, JsonElement> {
        val l = (if (list == "top") o.top else o.bot).toMutableList()
        if (i in l.indices && i + by in l.indices) l.add(i + by, l.removeAt(i))
        return list to words(l)
    }

    fun copy(o: PrintOpts, which: String, on: Boolean): Pair<String, JsonElement> =
        "copies" to buildJsonObject { COPIES.forEach { put(it, if (it == which) on else o.copies[it] == true) } }

    fun cols(c: Map<String, Col>): Pair<String, JsonElement> =
        "cols" to JsonObject(c.mapValues { (_, v) -> buildJsonObject { put("on", v.on); put("label", v.label) } })

    /** Back to the usual order, parts, margins and text sizes (the web's Reset). */
    fun reset(): Array<Pair<String, JsonElement>> {
        val d = PrintOpts()
        return arrayOf(
            "top" to words(d.top), "bot" to words(d.bot), "hide" to words(d.hide), "margin" to JsonPrimitive(d.margin), "area" to JsonPrimitive(d.area),
            "minRows" to JsonPrimitive(d.minRows), "nameSize" to JsonPrimitive(d.nameSize), "textSize" to JsonPrimitive(d.textSize),
        )
    }
}
