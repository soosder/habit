package de.soosser.dopamineparadise.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Scoped-Zugriff auf den Shared GameState.
 * Module lesen/schreiben ausschließlich unter ihrem eigenen
 * Key-Präfix `mod_<moduleId>.<name>` – andere Module-Keys
 * sind per Konvention unantastbar.
 */
class ScopedState(
    private val root: JSONObject,
    private val moduleId: String
) {
    private fun key(name: String): String = "mod_$moduleId.$name"

    fun get(key: String): Any? = root.opt(key(key))
    fun getString(key: String, default: String = ""): String = root.optString(key(key), default)
    fun getInt(key: String, default: Int = 0): Int = root.optInt(key(key), default)
    fun getLong(key: String, default: Long = 0L): Long = root.optLong(key(key), default)
    fun getDouble(key: String, default: Double = 0.0): Double = root.optDouble(key(key), default)
    fun getBoolean(key: String, default: Boolean = false): Boolean = root.optBoolean(key(key), default)
    fun getObject(key: String): JSONObject? = root.optJSONObject(key(key))
    fun getArray(key: String): JSONArray? = root.optJSONArray(key(key))

    fun put(key: String, value: Any?) {
        if (value == null) root.remove(key(key)) else root.put(key(key), value)
    }

    fun remove(key: String) {
        root.remove(key(key))
    }
}

/**
 * Kontext, der einem Modul in [Module.init] übergeben wird.
 * Bundelt alle Kanäle, über die ein Modul mit dem Kern
 * interagiert – ohne andere Module direkt zu kennen.
 */
class ModuleContext(
    val moduleId: String,
    val eventBus: EventBus,
    val extensions: ExtensionSlotRegistry,
    val state: ScopedState
) {
    /** EventBus-Subscription für einen bestimmten Event-Typ. */
    fun <T : GameEvent> onEvent(type: kotlin.reflect.KClass<T>, handler: (T) -> Unit) {
        eventBus.subscribe(type, handler)
    }

    /** Reified-Helfer: `ctx.onEvent<QuestCompleted> { ... }`. */
    inline fun <reified T : GameEvent> onEvent(noinline handler: (T) -> Unit) {
        eventBus.subscribe<T>(handler)
    }

    /** Veröffentlicht ein Event an Bus + Module. */
    fun publish(event: GameEvent) {
        eventBus.publish(event)
    }

    /** Bietet einen eigenen Sub-Slot an, an den andere andocken können. */
    fun declareSlot(slotName: String) {
        extensions.declareSlot(slotName)
    }

    /** Dockt einen eigenen Handler an einen (ggf. fremden) Slot an. */
    fun offerExtension(slotName: String, handler: (ExtensionContext) -> Unit) {
        extensions.registerExtension(slotName, moduleId, handler)
    }

    /** Fragt alle für `slotName` registrierten Erweiterungen ab. */
    fun extensionsFor(slotName: String): List<Extension> = extensions.extensionsFor(slotName)
}
