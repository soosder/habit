package de.soosser.dopamineparadise.core

import java.util.concurrent.CopyOnWriteArrayList
import kotlin.reflect.KClass

/**
 * Threadsicherer In-Memory-Event-Bus.
 * Publisher und Subscriber sind entkoppelt; Subscriber werden
 * synchron in Publish-Reihenfolge aufgerufen.
 */
class EventBus {

    private data class Subscription(
        val type: KClass<out GameEvent>,
        val handler: (GameEvent) -> Unit
    )

    private val subscriptions = CopyOnWriteArrayList<Subscription>()

    /** Abonniert einen bestimmten Event-Typ. */
    fun <T : GameEvent> subscribe(type: KClass<T>, handler: (T) -> Unit) {
        subscriptions.add(Subscription(type) { event -> handler(event as T) })
    }

    /** Reified-Helfer: `bus.subscribe<QuestCompleted> { ... }`. */
    inline fun <reified T : GameEvent> subscribe(noinline handler: (T) -> Unit) {
        subscribe(T::class, handler)
    }

    /** Entfernt alle Subscriptions eines Handlers (Referenzgleichheit). */
    fun clear() {
        subscriptions.clear()
    }

    /** Veröffentlicht ein Event an alle passenden Subscriptions. */
    fun publish(event: GameEvent) {
        subscriptions.forEach { sub ->
            if (sub.type.isInstance(event)) sub.handler(event)
        }
    }
}
