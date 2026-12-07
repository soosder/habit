package de.soosser.dopamineparadise.modules.quest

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
 * Zweites Modul: Quest-Kern (Aufgaben starten/erledigen,
 * Tages-Impuls, Drop-Impulse).
 *
 * Kapselt die Quest-Aktionen und delegiert State-Mutationen
 * weiterhin an [StateOps] – SharedPreferences-Format und
 * bestehenden State bleiben unverändert. Zusätzlich:
 *
 *  - deklariert den Sub-Slot `quest.on_completed`: Zusatz-
 *    Bausteine (Bonus-XP, Sound, Deko) können sich per
 *    `ctx.offerExtension("quest.on_completed") { ... }`
 *    einklinken, ohne dieses Modul zu ändern. Der Handler
 *    erhält das completeQuest-Result als `payload`.
 *  - publiziert bei erledigter Quest [GameEvent.QuestCompleted]
 *    über `core.dispatch` (erreicht Module.onEvent + EventBus).
 */
class QuestCoreModule(private val core: AppCore) : Module {

    override val id: String = "quest"
    override val screens: List<ScreenDef> = listOf(ScreenDef("quest", "Aufgabe"))

    /** Sub-Slot für „Quest erledigt"-Erweiterungen. */
    val onCompletedSlot: String = "quest.on_completed"

    private lateinit var ctx: ModuleContext

    override fun init(ctx: ModuleContext) {
        this.ctx = ctx
        ctx.declareSlot(onCompletedSlot)
    }

    // ---- Lesender Zugriff (wie zuvor über StateOps) ----

    fun activeQuest(state: JSONObject): JSONObject? = state.optJSONObject("activeQuest")
    fun pendingDaily(state: JSONObject): JSONObject? = StateOps.pendingDaily(state)
    fun dropQueue(state: JSONObject): JSONArray = StateOps.dropQueue(state)

    // ---- Schreibende Aktionen (delegiert an StateOps) ----

    fun startQuest(state: JSONObject, title: String, focusMinutes: Int) {
        StateOps.startQuest(state, title, focusMinutes)
    }

    fun cancelQuest(state: JSONObject) {
        StateOps.cancelQuest(state)
    }

    fun usePendingDaily(state: JSONObject): Boolean = StateOps.usePendingDaily(state)

    fun dismissPendingDaily(state: JSONObject) {
        StateOps.dismissPendingDaily(state)
    }

    fun useDropItem(state: JSONObject, index: Int): String? = StateOps.useDropItem(state, index)

    /**
     * Erledigt die aktive Quest. Bei Erfolg: GameEvent +
     * Slot-Extensions. Gibt das Result-Objekt zurück
     * ({xp, coins, leveled, level}) oder null.
     */
    fun completeQuest(state: JSONObject): JSONObject? {
        val questId = state.optJSONObject("activeQuest")?.optString("id", "") ?: ""
        val res = StateOps.completeQuest(state) ?: return null
        core.dispatch(
            GameEvent.QuestCompleted(
                questId = questId,
                xpGained = res.optInt("xp", 0),
                coinsGained = res.optInt("coins", 0),
                leveledUp = res.optBoolean("leveled", false)
            )
        )
        if (::ctx.isInitialized) {
            ctx.extensionsFor(onCompletedSlot).forEach { ext ->
                ext.handler(ExtensionContext(onCompletedSlot, id, res))
            }
        }
        return res
    }

    override fun onEvent(event: GameEvent): Boolean = false
}
