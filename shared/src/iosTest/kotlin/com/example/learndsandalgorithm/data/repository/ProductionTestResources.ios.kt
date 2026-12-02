package com.example.learndsandalgorithm.data.repository

import learndsandalgorithm.shared.generated.resources.Res

internal actual suspend fun readProductionTestResource(path: String): String =
    Res.readBytes(path).decodeToString()
