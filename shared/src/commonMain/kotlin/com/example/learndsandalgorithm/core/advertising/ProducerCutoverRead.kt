package com.example.learndsandalgorithm.core.advertising

/**
 * Read-only inspection of a durable advertising producer.
 *
 * Missing storage is not proof of a clean installation.
 * Present storage is not proof of historical provenance.
 */
internal sealed interface ProducerCutoverRead<out T> {

    data object Missing : ProducerCutoverRead<Nothing>

    data object Invalid : ProducerCutoverRead<Nothing>

    data class Present<T>(
        val snapshot: T
    ) : ProducerCutoverRead<T>
}