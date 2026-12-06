package de.soosser.dopamineparadise.core

import org.json.JSONObject

/**
 * Zentrales Fundament: bündelt GameState, EventBus,
 * ExtensionSlot-Registry und ModuleRegistry.
 *
 * [state] ist der gemeinsame JSONObject-State (derzeit derselbe
 * wie in SharedPreferences via AppRepository). StateOps bleibt
 * vorerst als Fassade/Kompatibilitätsschicht bestehen; neue
 * Module sollten über [ModuleContext.state] (ScopedState) oder
 * GameEvents arbeiten.
 */
class AppCore(stateRoot: JSONObject? = null) {

    val state: JSONObject = stateRoot ?: JSONObject()
    val eventBus: EventBus = EventBus()
    val extensions: ExtensionSlotRegistry = ExtensionSlotRegistry()
    val modules: ModuleRegistry = ModuleRegistry(eventBus, extensions, state)

    private var initialized = false

    /** Registriert ein Modul (vor oder nach [init] – wird beim initAll nachgezogen). */
    fun register(module: Module) {
        modules.register(module)
        if (initialized) {
            // Modul spät registriert: sofort initialisieren
            val ctx = ModuleContext(
                moduleId = module.id,
                eventBus = eventBus,
                extensions = extensions,
                state = ScopedState(state, module.id)
            )
            module.init(ctx)
        }
    }

    /** Initialisiert alle registrierten Module (idempotent). */
    fun init() {
        if (!initialized) {
            initialized = true
            modules.initAll()
        }
    }

    /**
     * Veröffentlicht ein Event: erst an alle Module ([Module.onEvent]),
     * dann an alle EventBus-Subscriber.
     */
    fun dispatch(event: GameEvent) {
        modules.dispatch(event)
        eventBus.publish(event)
    }

    /** Alle registrierten Slot-Namen (für UI/Debug). */
    fun slotNames(): List<String> = extensions.slotNames()
}
