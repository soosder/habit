package de.soosser.dopamineparadise.core

/** Deklarative Beschreibung eines Screens/Moduls für die Shell. */
data class ScreenDef(
    val id: String,
    val title: String,
    val order: Int = 0
)

/**
 * Vertrag für ein Spiel-Modul (Kiste, Quest, Paradies, …).
 *
 * Ein Modul:
 *  - deklariert optional Screens ([screens]), die die Shell rendern kann,
 *  - wird einmalig per [init] initialisiert und erhält dabei einen
 *    [ModuleContext] (EventBus, ExtensionSlots, ScopedState),
 *  - kann auf [GameEvent]s reagieren ([onEvent]); Rückgabe `true`
 *    bedeutet „Event konsumiert" (informativ, andere Module
 *    werden trotzdem weiter benachrichtigt).
 */
interface Module {
    val id: String
    val screens: List<ScreenDef> get() = emptyList()

    fun init(ctx: ModuleContext) {}

    /** @return true, wenn das Modul das Event verarbeitet hat. */
    fun onEvent(event: GameEvent): Boolean = false
}
