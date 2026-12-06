package de.soosser.dopamineparadise.core

import java.util.concurrent.CopyOnWriteArrayList

/** Context, der an einen Extension-Handler übergeben wird. */
data class ExtensionContext(
    val slotName: String,
    val sourceModuleId: String,
    val payload: Any? = null
)

/** Ein registrierter Extension-Beitrag. */
data class Extension(
    val slotName: String,
    val ownerModuleId: String,
    val handler: (ExtensionContext) -> Unit
)

/**
 * Registry für benannte Erweiterungs-Slots (Sub-Slots).
 *
 * Kernel und Module können eigene Slots anbieten
 * (z. B. "crate.header", "quest.after_complete"), an die
 * andere Module oder Zusätze andocken – ohne den Anbieter
 * umzubauen.
 *
 * Threadsicher über CopyOnWriteArrayList.
 */
class ExtensionSlotRegistry {

    private val extensions = CopyOnWriteArrayList<Extension>()
    private val declaredSlots = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** Markiert `slotName` als angeboten (Provider-Seite), ohne Handler. */
    fun declareSlot(slotName: String) {
        declaredSlots.add(slotName)
    }

    /** Alle explizit deklarierten Slot-Namen. */
    fun declaredSlotNames(): List<String> = declaredSlots.toList()

    /** Registriert `handler` für `slotName` unter `ownerModuleId`. */
    fun registerExtension(
        slotName: String,
        ownerModuleId: String,
        handler: (ExtensionContext) -> Unit
    ) {
        extensions.add(Extension(slotName, ownerModuleId, handler))
    }

    /** Alle für `slotName` registrierten Erweiterungen, in Registrierungsreihenfolge. */
    fun extensionsFor(slotName: String): List<Extension> =
        extensions.filter { it.slotName == slotName }

    /** Alle registrierten Slot-Namen (dedupliziert). */
    fun slotNames(): List<String> = extensions.map { it.slotName }.distinct()
}
