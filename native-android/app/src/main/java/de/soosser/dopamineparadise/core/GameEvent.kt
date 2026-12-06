package de.soosser.dopamineparadise.core

/**
 * Ereignisse des Spielkerns. Mit [EventBus] und [Module.onEvent]
 * entkoppelt von konkreten Aufrufern (z. B. StateOps, UI-Buttons).
 */
sealed interface GameEvent {

    /** Eine Quest wurde erfolgreich abgeschlossen. */
    data class QuestCompleted(
        val questId: String,
        val xpGained: Int,
        val coinsGained: Int,
        val leveledUp: Boolean
    ) : GameEvent

    /** Ein daily_drop wurde importiert. */
    data class DropImported(
        val added: Int,
        val signature: String
    ) : GameEvent

    /** Eine Kiste wurde geöffnet. */
    data class CrateOpened(
        val kind: String,
        val rarity: String,
        val lootType: String
    ) : GameEvent

    /** Ein Paradies-Grundstück wurde gebaut. */
    data class PlotBuilt(
        val plotId: String,
        val plotName: String,
        val cost: Int
    ) : GameEvent
}
