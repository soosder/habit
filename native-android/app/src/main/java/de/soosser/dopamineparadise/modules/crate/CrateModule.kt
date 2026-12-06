package de.soosser.dopamineparadise.modules.crate

import de.soosser.dopamineparadise.core.AppCore
import de.soosser.dopamineparadise.core.ExtensionContext
import de.soosser.dopamineparadise.core.GameEvent
import de.soosser.dopamineparadise.core.Module
import de.soosser.dopamineparadise.core.ModuleContext
import de.soosser.dopamineparadise.core.ScreenDef
import de.soosser.dopamineparadise.data.StateOps
import org.json.JSONObject

/**
 * Erstes echtes Modul: Kisten & Loot.
 *
 * Kapselt die Kisten-Logik (Status, Öffnen, Loot, Templates)
 * und delegiert die eigentliche Zustandsmutation weiterhin an
 * [StateOps] – das SharedPreferences-State-Format bleibt
 * unverändert. Zusätzlich:
 *
 *  - deklariert den Sub-Slot `crate.on_opened`: Zusatz-Bausteine
 *    (Bonus-Effekte, Mini-Puzzle, Deko) können sich per
 *    `ctx.offerExtension("crate.on_opened") { ... }` einklinken,
 *    ohne dieses Modul zu ändern. Der Handler erhält das
 *    Loot-Objekt als `ExtensionContext.payload`.
 *  - publiziert bei erfolgreicher Öffnung [GameEvent.CrateOpened]
 *    über `core.dispatch` (erreicht Module.onEvent + EventBus).
 */
class CrateModule(private val core: AppCore) : Module {

    override val id: String = "crate"
    override val screens: List<ScreenDef> = listOf(ScreenDef("crate", "Kisten"))

    /** Sub-Slot für "Kiste geöffnet"-Erweiterungen. */
    val onOpenedSlot: String = "crate.on_opened"

    private lateinit var ctx: ModuleContext

    override fun init(ctx: ModuleContext) {
        this.ctx = ctx
        ctx.declareSlot(onOpenedSlot)
    }

    // ---- Delegierten StateOps-Zugriff (verhalten sich wie zuvor) ----

    fun crateStatus(state: JSONObject, kind: String): String = StateOps.crateStatus(state, kind)
    fun claimedCrates(state: JSONObject): JSONObject = StateOps.claimedCrates(state)
    fun lastLoot(state: JSONObject): JSONObject? = StateOps.lastLoot(state)
    fun latestCrateTemplate(state: JSONObject): JSONObject? = StateOps.latestCrateTemplate(state)

    /**
     * Öffnet eine Kiste. Bei Erfolg: GameEvent + Slot-Extensions.
     * Gibt das Loot-Objekt zurück (wie StateOps.openCrate) oder null.
     */
    fun openCrate(state: JSONObject, kind: String): JSONObject? {
        val loot = StateOps.openCrate(state, kind) ?: return null
        val rarity = loot.optString("rarity", "common")
        val lootType = loot.optString("type", "")
        core.dispatch(GameEvent.CrateOpened(kind = kind, rarity = rarity, lootType = lootType))
        if (::ctx.isInitialized) {
            ctx.extensionsFor(onOpenedSlot).forEach { ext ->
                ext.handler(ExtensionContext(onOpenedSlot, id, loot))
            }
        }
        return loot
    }

    override fun onEvent(event: GameEvent): Boolean = false
}
