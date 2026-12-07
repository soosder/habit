package de.soosser.dopamineparadise.modules.paradise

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
 * Drittes Modul: Paradies-Aufbau (Parzellen kaufen/bauen).
 *
 * Kapselt plots/buildPlot und delegiert State-Mutationen an
 * [StateOps] – SharedPreferences-Format bleibt unverändert.
 *
 *  - deklariert den Sub-Slot `paradise.on_plot_built`: Zusatz-
 *    Bausteine (Dekoration, Sound, Mini-Quest) können sich per
 *    `ctx.offerExtension("paradise.on_plot_built") { ... }`
 *    einklinken. Der Handler erhält Plot-Infos als `payload`.
 *  - publiziert bei erfolgreichem Bau [GameEvent.PlotBuilt]
 *    über `core.dispatch` (erreicht Module.onEvent + EventBus).
 */
class ParadiseModule(private val core: AppCore) : Module {

    override val id: String = "paradise"
    override val screens: List<ScreenDef> = listOf(ScreenDef("paradise", "Paradies"))

    /** Sub-Slot für „Parzelle gebaut"-Erweiterungen. */
    val onPlotBuiltSlot: String = "paradise.on_plot_built"

    private lateinit var ctx: ModuleContext

    override fun init(ctx: ModuleContext) {
        this.ctx = ctx
        ctx.declareSlot(onPlotBuiltSlot)
    }

    // ---- Lesender Zugriff ----

    fun plots(state: JSONObject): JSONArray = StateOps.plots(state)

    // ---- Schreibende Aktionen ----

    /**
     * Baut die Parzelle an `index`. Bei Erfolg: GameEvent +
     * Slot-Extensions. Gibt true zurück, wenn gebaut wurde.
     */
    fun buildPlot(state: JSONObject, index: Int): Boolean {
        val plot = plots(state).optJSONObject(index) ?: return false
        val plotId = plot.optString("id", "")
        val plotName = plot.optString("name", "Parzelle")
        val cost = plot.optInt("cost", 0)
        val ok = StateOps.buildPlot(state, index)
        if (!ok) return false
        core.dispatch(GameEvent.PlotBuilt(plotId = plotId, plotName = plotName, cost = cost))
        if (::ctx.isInitialized) {
            val payload = JSONObject().apply {
                put("plotId", plotId); put("plotName", plotName); put("cost", cost)
            }
            ctx.extensionsFor(onPlotBuiltSlot).forEach { ext ->
                ext.handler(ExtensionContext(onPlotBuiltSlot, id, payload))
            }
        }
        return true
    }

    override fun onEvent(event: GameEvent): Boolean = false
}
