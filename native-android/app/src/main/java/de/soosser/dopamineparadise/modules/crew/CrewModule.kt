package de.soosser.dopamineparadise.modules.crew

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
 * Viertes Modul: Begleiter/Crew & Freunde.
 *
 * Kapselt crew/friends-Zugriffe und -Aktionen und delegiert
 * State-Mutationen an [StateOps] – SharedPreferences-Format
 * bleibt unverändert.
 *
 *  - deklariert den Sub-Slot `crew.on_member_added`: Zusatz-
 *    Bausteine (Willkommens-Quest, Deko, Sound) können sich per
 *    `ctx.offerExtension("crew.on_member_added") { ... }`
 *    einklinken. Der Handler erhält {kind, name} als `payload`.
 */
class CrewModule(private val core: AppCore) : Module {

    override val id: String = "crew"
    override val screens: List<ScreenDef> = listOf(ScreenDef("crew", "Crew"))

    /** Sub-Slot für „Crew-Mitglied/Freund hinzugefügt"-Erweiterungen. */
    val onMemberAddedSlot: String = "crew.on_member_added"

    private lateinit var ctx: ModuleContext

    override fun init(ctx: ModuleContext) {
        this.ctx = ctx
        ctx.declareSlot(onMemberAddedSlot)
    }

    // ---- Lesender Zugriff ----

    fun crew(state: JSONObject): JSONArray = StateOps.crew(state)
    fun friends(state: JSONObject): JSONArray = StateOps.friends(state)

    // ---- Schreibende Aktionen ----

    /** Rekrutiert einen Begleiter (25 Coins). Gibt true bei Erfolg zurück. */
    fun recruitCrew(state: JSONObject): Boolean {
        val before = crew(state).length()
        val ok = StateOps.recruitCrew(state)
        if (ok) notifyAdded("crew", crew(state).optJSONObject(before)?.optString("name", "?") ?: "?")
        return ok
    }

    /** Lädt einen Freund ein (10 Coins). Gibt true bei Erfolg zurück. */
    fun inviteFriend(state: JSONObject): Boolean {
        val before = friends(state).length()
        val ok = StateOps.inviteFriend(state)
        if (ok) notifyAdded("friend", friends(state).optJSONObject(before)?.optString("name", "?") ?: "?")
        return ok
    }

    private fun notifyAdded(kind: String, name: String) {
        if (::ctx.isInitialized) {
            val payload = JSONObject().apply {
                put("kind", kind); put("name", name)
            }
            ctx.extensionsFor(onMemberAddedSlot).forEach { ext ->
                ext.handler(ExtensionContext(onMemberAddedSlot, id, payload))
            }
        }
    }

    override fun onEvent(event: GameEvent): Boolean = false
}
