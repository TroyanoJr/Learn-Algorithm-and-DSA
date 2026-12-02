package com.example.learndsandalgorithm.data.repository

/** Reads the production Compose resources without relying on Android APIs in host tests. */
internal expect suspend fun readProductionTestResource(path: String): String

internal fun productionTestContentRepository(): ContentRepositoryImpl =
    ContentRepositoryImpl(readResourceText = ::readProductionTestResource)
