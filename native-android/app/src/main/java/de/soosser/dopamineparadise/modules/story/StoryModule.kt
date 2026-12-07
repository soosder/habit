package de.soosser.dopamineparadise.modules.story

import de.soosser.dopamineparadise.core.AppCore
import de.soosser.dopamineparadise.core.ExtensionContext
import de.soosser.dopamineparadise.core.GameEvent
import de.soosser.dopamineparadise.core.Module
import de.soosser.dopamineparadise.core.ModuleContext
import de.soosser.dopamineparadise.core.ScreenDef
import de.soosser.dopamineparadise.data.StateOps
import org.json.JSONArray
import org.json.JSONObject

/**
 * Fünftes Modul: Story / Mikro-Kapitel.
 *
 * Kapselt storyChapters-Zugriffe und nextStory-Aktionen und
 * delegiert State-Mutationen an [StateOps] – SharedPreferences-
 * Format bleibt unverändert.
 *
 *  - deklariert den Sub-Slot `story.on_chapter_added`: Zusatz-
 *    Bausteine (Lesebestätigung, Sound, Deko) können sich per
 *    `ctx.offerExtension("story.on_chapter_added") { ... }`
 *    einklinken. Der Handler erhält {title, id} als `payload`.
 */
class StoryModule(private val core: AppCore) : Module {

    override val id: String = "story"
    override val screens: List<ScreenDef> = listOf(ScreenDef("story", "Story"))

    /** Sub-Slot für „Story-Kapitel hinzugefügt"-Erweiterungen. */
    val onChapterAddedSlot: String = "story.on_chapter_added"

    private lateinit var ctx: ModuleContext

    override fun init(ctx: ModuleContext) {
        this.ctx = ctx
        ctx.declareSlot(onChapterAddedSlot)
    }

    // ---- Lesender Zugriff ----

    fun storyChapters(state: JSONObject): JSONArray = StateOps.storyChapters(state)

    // ---- Schreibende Aktionen ----

    /** Kauft das nächste Kapitel (5 Coins). Gibt true bei Erfolg zurück. */
    fun nextStory(state: JSONObject): Boolean {
        val before = storyChapters(state).length()
        val ok = StateOps.nextStory(state)
        if (ok) {
            val added = storyChapters(state).optJSONObject(before)
            notifyAdded(added?.optString("id", "?") ?: "?", added?.optString("title", "?") ?: "?")
        }
        return ok
    }

    private fun notifyAdded(id: String, title: String) {
        if (::ctx.isInitialized) {
            val payload = JSONObject().apply {
                put("id", id); put("title", title)
            }
            ctx.extensionsFor(onChapterAddedSlot).forEach { ext ->
                ext.handler(ExtensionContext(onChapterAddedSlot, id, payload))
            }
        }
    }

    override fun onEvent(event: GameEvent): Boolean = false
}
