package com.example.learndsandalgorithm.data.repository

import java.io.File

internal actual suspend fun readProductionTestResource(path: String): String {
    val resourcePath = "composeResources/learndsandalgorithm.shared.generated.resources/$path"
    val stream = Thread.currentThread().contextClassLoader?.getResourceAsStream(resourcePath)
        ?: File("src/commonMain/composeResources/$path").takeIf { it.exists() }?.inputStream()
        ?: File("shared/src/commonMain/composeResources/$path").takeIf { it.exists() }?.inputStream()
        ?: error("Resource not found: $path")
    return stream.bufferedReader().use { it.readText() }
}
