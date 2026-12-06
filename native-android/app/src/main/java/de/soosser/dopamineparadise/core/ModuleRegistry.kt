package de.soosser.dopamineparadise.core

import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Registriert und initialisiert Module. Jeder Modul-Context
 * bekommt einen eigenen ScopedState-Bereich (`mod_<id>.*`).
 */
class ModuleRegistry(
    private val eventBus: EventBus,
    private val extensions: ExtensionSlotRegistry,
    private val stateRoot: JSONObject
) {
    private val modules = CopyOnWriteArrayList<Module>()
    private val initializedIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun register(module: Module) {
        modules.add(module)
    }

    fun modules(): List<Module> = modules.toList()

    /** Initialisiert alle registrierten Module genau einmal. */
    fun initAll() {
        modules.forEach { module ->
            if (initializedIds.add(module.id)) {
                val ctx = ModuleContext(
                    moduleId = module.id,
                    eventBus = eventBus,
                    extensions = extensions,
                    state = ScopedState(stateRoot, module.id)
                )
                module.init(ctx)
            }
        }
    }

    /** Leitet ein Event an alle Module weiter (jeder entscheidet via onEvent). */
    fun dispatch(event: GameEvent) {
        modules.forEach { it.onEvent(event) }
    }
}
