package de.soosser.dopamineparadise.modules.concept

import de.soosser.dopamineparadise.core.ExtensionContext
import de.soosser.dopamineparadise.core.GameEvent
import de.soosser.dopamineparadise.core.Module
import de.soosser.dopamineparadise.core.ModuleContext
import de.soosser.dopamineparadise.core.ScreenDef
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/**
 * Konzept-Modul:Impulse/Concepts (Quest-, Loot-, Story-,
 * Paradies- und Crew-Ideen) anlegen, lesen und löschen.
 *
 * Reine State-Transformationen auf dem gemeinsamen
 * GameState-JSONObject – StateOps bleibt als Fassade für
 * bestehende Aufrufer erhalten und delegiert hierher.
 *
 *  - deklariert den Sub-Slot `concept.on_changed`: Zusatz-
 *    Bausteine (Benachrichtigung, Statistik, Deko) können sich
 *    per `ctx.offerExtension("concept.on_changed") { ... }`
 *    einklinken. Der Handler erhält {action, id, text, kind}
 *    als `payload` (action = "added" | "deleted").
 */
object ConceptModule : Module {

    override val id: String = "concept"
    override val screens: List<ScreenDef> = listOf(ScreenDef("concept", "Konzepte"))

    /** Sub-Slot für Konzept-Änderungen (added/deleted). */
    val onChangedSlot: String = "concept.on_changed"

    /** Kanonische Standard-Konzepttexte (Single Source für StateOps + Fallback). */
    val DEFAULT_CONCEPT_TEXTS = listOf(
        "10 Minuten an die frische Luft",
        "Eine Mini-Kiste öffnen",
        "Erstes Paradies-Beet pflanzen",
        "5 Minuten dehnen",
        "Eine kleine Errungenschaft notieren"
    )

    private lateinit var ctx: ModuleContext

    override fun init(ctx: ModuleContext) {
        this.ctx = ctx
        ctx.declareSlot(onChangedSlot)
    }

    // ---- Hilfsfunktionen (self-contained, kein StateOps-Zugriff) ----

    private fun nowIso(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date())

    private fun uid(prefix: String): String =
        "${prefix}_${System.currentTimeMillis().toString(36)}_${Random.nextInt(1000, 9999)}"

    private fun ensureArr(parent: JSONObject, key: String): JSONArray {
        val existing = parent.optJSONArray(key)
        if (existing != null) return existing
        val created = JSONArray()
        parent.put(key, created)
        return created
    }

    // ---- Öffentliche Operationen ----

    /** Alle Konzepte (auch inaktive). */
    fun concepts(s: JSONObject): JSONArray = ensureArr(s, "concepts")

    /** Texte aller aktiven Konzepte; Fallback auf Standard-Texte. */
    fun activeConcepts(s: JSONObject): List<String> {
        val out = mutableListOf<String>()
        val arr = s.optJSONArray("concepts")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                if (c.optBoolean("active", true)) out.add(c.optString("text", ""))
            }
        }
        return out.filter { it.isNotBlank() }.ifEmpty { DEFAULT_CONCEPT_TEXTS }
    }

    /** Legt ein Konzept an (prepend, id/text/kind/active/created_at). */
    fun addConcept(s: JSONObject, text: String, kind: String): JSONObject {
        val concept = JSONObject().apply {
            put("id", uid("concept"))
            put("text", text.take(220))
            put("kind", kind)
            put("active", true)
            put("created_at", nowIso())
        }
        ensureArr(s, "concepts").put(0, concept)
        notifyChanged("added", concept.optString("id"), concept.optString("text"), kind)
        return concept
    }

    /** Löscht ein Konzept per id. Feuert Slot nur bei tatsächlichem Entfernen. */
    fun deleteConcept(s: JSONObject, id: String) {
        val arr = ensureArr(s, "concepts")
        val kept = JSONArray()
        var removedText: String? = null
        var removedKind: String? = null
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            if (c.optString("id") == id) {
                removedText = c.optString("text", "")
                removedKind = c.optString("kind", "")
            } else {
                kept.put(c)
            }
        }
        if (removedText != null || removedKind != null) {
            s.put("concepts", kept)
            notifyChanged("deleted", id, removedText ?: "", removedKind ?: "")
        } else {
            s.put("concepts", kept)
        }
    }

    // ---- Slot-Notification ----

    private fun notifyChanged(action: String, id: String, text: String, kind: String) {
        if (::ctx.isInitialized) {
            val payload = JSONObject().apply {
                put("action", action)
                put("id", id)
                put("text", text)
                put("kind", kind)
            }
            ctx.extensionsFor(onChangedSlot).forEach { ext ->
                ext.handler(ExtensionContext(slotName = onChangedSlot, sourceModuleId = this@ConceptModule.id, payload = payload))
            }
        }
    }

    override fun onEvent(event: GameEvent): Boolean = false
}
