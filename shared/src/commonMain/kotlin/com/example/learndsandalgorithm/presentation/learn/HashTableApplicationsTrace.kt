package com.example.learndsandalgorithm.presentation.learn

internal enum class ApplicationScenario {
    FREQUENCY_COUNTER,
    RANGE_QUERY_COMPARISON,
    MUTABLE_KEY_PITFALL
}

internal data class FrequencyPair(
    val char: Char,
    val count: Int
)

internal data class ApplicationsTraceStep(
    val scenario: ApplicationScenario,
    val inputText: String? = null,
    val currentCharIndex: Int? = null,
    val currentChar: Char? = null,
    val freqMap: List<FrequencyPair> = emptyList(),
    val rangeMin: Int? = null,
    val rangeMax: Int? = null,
    val bstKeys: List<Int>? = null,
    val bstVisitedKeys: Set<Int> = emptySet(),
    val bstMatchedKeys: Set<Int> = emptySet(),
    val hashBucketKeys: List<Int?>? = null,
    val hashVisitedBuckets: Set<Int> = emptySet(),
    val originalKeyId: Int? = null,
    val mutatedKeyId: Int? = null,
    val storedSlotIndex: Int? = null,
    val searchedSlotIndex: Int? = null,
    val keyMutated: Boolean = false,
    val keyInserted: Boolean = true,
    val explanation: String,
    val badgeText: String,
    val isTerminal: Boolean = false
)

internal fun hashApplicationStatus(step: ApplicationsTraceStep): String = when (step.scenario) {
    ApplicationScenario.FREQUENCY_COUNTER -> "FREQUENCY COUNTER"
    ApplicationScenario.RANGE_QUERY_COMPARISON -> "HASH MAP vs BST (RANGE QUERY)"
    ApplicationScenario.MUTABLE_KEY_PITFALL -> when {
        step.isTerminal -> "LOOKUP FAILED"
        step.searchedSlotIndex != null -> "LOOKUP IN PROGRESS"
        step.keyMutated -> "KEY MUTATED"
        else -> "MUTABLE KEY PITFALL"
    }
}

internal object HashTableApplicationsTrace {

    fun stepsForScenario(scenario: ApplicationScenario): List<ApplicationsTraceStep> {
        return when (scenario) {
            ApplicationScenario.FREQUENCY_COUNTER -> generateFrequencyCounterSteps()
            ApplicationScenario.RANGE_QUERY_COMPARISON -> generateRangeQuerySteps()
            ApplicationScenario.MUTABLE_KEY_PITFALL -> generateMutableKeySteps()
        }
    }

    private fun generateFrequencyCounterSteps(): List<ApplicationsTraceStep> {
        val steps = mutableListOf<ApplicationsTraceStep>()
        val text = "aabcc"
        val map = mutableMapOf<Char, Int>()

        fun snapshot(
            idx: Int? = null,
            char: Char? = null,
            isTerminal: Boolean = false,
            explanation: String,
            badgeText: String
        ) = ApplicationsTraceStep(
            scenario = ApplicationScenario.FREQUENCY_COUNTER,
            inputText = text,
            currentCharIndex = idx,
            currentChar = char,
            freqMap = map.map { FrequencyPair(it.key, it.value) },
            isTerminal = isTerminal,
            explanation = explanation,
            badgeText = badgeText
        )

        steps.add(
            snapshot(
                explanation = "Read '$text' one character at a time; update counts in expected O(1) with suitable hashing.",
                badgeText = "READY · INPUT: \"$text\""
            )
        )

        text.forEachIndexed { i, c ->
            val isDuplicate = map.containsKey(c)
            val newCount = (map[c] ?: 0) + 1
            map[c] = newCount

            val statusStr = if (isDuplicate) "DUPLICATE '$c' → count = $newCount" else "NEW CHAR '$c' → count = 1"
            steps.add(
                snapshot(
                    idx = i,
                    char = c,
                    explanation = "Index $i: read '$c'. ${if (isDuplicate) "Existing key; increment count to $newCount." else "New key; insert count 1."}",
                    badgeText = "STEP ${i + 1}/5: $statusStr"
                )
            )
        }

        steps.add(
            snapshot(
                isTerminal = true,
                explanation = "Result: {'a': 2, 'b': 1, 'c': 2}. With suitable hashing: expected O(1) per update, expected O(n) total.",
                badgeText = "COMPLETE"
            )
        )

        return steps
    }

    private fun generateRangeQuerySteps(): List<ApplicationsTraceStep> {
        val steps = mutableListOf<ApplicationsTraceStep>()
        val rangeMin = 10
        val rangeMax = 25
        val hashBuckets = listOf(42, 15, 7, 91, 18, 3, 22, 60)
        val bstSortedKeys = listOf(3, 7, 15, 18, 22, 42, 60, 91)

        fun snapshot(
            hashVisited: Set<Int> = emptySet(),
            bstVisited: Set<Int> = emptySet(),
            bstMatched: Set<Int> = emptySet(),
            isTerminal: Boolean = false,
            explanation: String,
            badgeText: String
        ) = ApplicationsTraceStep(
            scenario = ApplicationScenario.RANGE_QUERY_COMPARISON,
            rangeMin = rangeMin,
            rangeMax = rangeMax,
            hashBucketKeys = hashBuckets,
            hashVisitedBuckets = hashVisited,
            bstKeys = bstSortedKeys,
            bstVisitedKeys = bstVisited,
            bstMatchedKeys = bstMatched,
            isTerminal = isTerminal,
            explanation = explanation,
            badgeText = badgeText
        )

        steps.add(
            snapshot(
                explanation = "Range [10..25]: hash table keys are unordered; a balanced BST keeps keys ordered.",
                badgeText = "READY · RANGE [10..25]"
            )
        )

        // Hash Table Range Query Scan
        val matchingHash = mutableSetOf<Int>()
        hashBuckets.indices.forEach { idx ->
            matchingHash.add(idx)
            val valAtIdx = hashBuckets[idx]
            val inRange = valAtIdx in rangeMin..rangeMax
            steps.add(
                snapshot(
                    hashVisited = matchingHash.toSet(),
                    explanation = "Bucket [$idx] = $valAtIdx: ${if (inRange) "in range [10..25]" else "outside range"}. Hash scan checks all buckets and N entries: O(capacity + N).",
                    badgeText = "HASH TABLE SCAN: [$idx] = $valAtIdx"
                )
            )
        }

        // BST Range Query Scan
        // Use a specific balanced BST obtained by choosing the midpoint of each sorted range.
        // Visit boundary ancestors as well as matches, pruning only impossible subtrees.
        val visitedBst = linkedSetOf<Int>()
        fun visit(low: Int, high: Int) {
            if (low > high) return
            val mid = low + (high - low) / 2
            val key = bstSortedKeys[mid]
            visitedBst.add(key)
            if (key > rangeMin) visit(low, mid - 1)
            if (key < rangeMax) visit(mid + 1, high)
        }
        visit(0, bstSortedKeys.lastIndex)
        val matchingBst = visitedBst.filter { it in rangeMin..rangeMax }.toSet()
        steps.add(
            snapshot(
                hashVisited = hashBuckets.indices.toSet(),
                bstVisited = visitedBst,
                bstMatched = matchingBst,
                isTerminal = true,
                explanation = "Balanced midpoint BST, range [10..25]: visits 7 and 42 (orange boundaries); matches {15, 18, 22} (green). Range traversal costs O(log N + k); BST supports ordered keys and range queries.",
                badgeText = "BST RANGE MATCH: {15, 18, 22}"
            )
        )

        return steps
    }

    private fun generateMutableKeySteps(): List<ApplicationsTraceStep> {
        val steps = mutableListOf<ApplicationsTraceStep>()
        val originalId = 101
        val mutatedId = 999
        val capacity = 8
        val originalSlot = originalId % capacity // 101 % 8 = 5
        val mutatedSlot = mutatedId % capacity   // 999 % 8 = 7

        fun snapshot(
            keyMutated: Boolean = false,
            keyInserted: Boolean = true,
            searchedSlot: Int? = null,
            isTerminal: Boolean = false,
            explanation: String,
            badgeText: String
        ) = ApplicationsTraceStep(
            scenario = ApplicationScenario.MUTABLE_KEY_PITFALL,
            originalKeyId = originalId,
            mutatedKeyId = mutatedId,
            storedSlotIndex = originalSlot,
            searchedSlotIndex = searchedSlot,
            keyMutated = keyMutated,
            keyInserted = keyInserted,
            isTerminal = isTerminal,
            explanation = explanation,
            badgeText = badgeText
        )

        steps.add(
            snapshot(
                keyInserted = false,
                explanation = "Fields used by hash and equality must stay stable while a key is stored.",
                badgeText = "READY · MUTABLE KEY PITFALL"
            )
        )

        // Step 1: Insert Key
        steps.add(
            snapshot(
                explanation = "Insert key User(id=$originalId): hash($originalId) % 8 = $originalSlot. Store entry in bucket [$originalSlot].",
                badgeText = "INSERT: User(id=$originalId) AT [$originalSlot]"
            )
        )

        // Step 2: Mutate Key in place
        steps.add(
            snapshot(
                keyMutated = true,
                explanation = "Mutate user.id: $originalId → $mutatedId while the entry stays in bucket [$originalSlot].",
                badgeText = "KEY MUTATED: $originalId → $mutatedId"
            )
        )

        // Step 3: Attempt Lookup
        steps.add(
            snapshot(
                keyMutated = true,
                searchedSlot = mutatedSlot,
                explanation = "get(user) recomputes hash($mutatedId) % 8 = $mutatedSlot; lookup checks bucket [$mutatedSlot].",
                badgeText = "LOOKUP: HASH($mutatedId) → BUCKET [$mutatedSlot]"
            )
        )

        // Step 4: Lookup Failure
        steps.add(
            snapshot(
                keyMutated = true,
                searchedSlot = mutatedSlot,
                isTerminal = true,
                explanation = "Bucket [$mutatedSlot] is empty; entry remains trapped in bucket [$originalSlot] under old hash. Lesson: Keep hash- and equality-relevant key fields stable while stored.",
                badgeText = "ENTRY UNFINDABLE! (TRAPPED AT [$originalSlot])"
            )
        )

        return steps
    }
}
