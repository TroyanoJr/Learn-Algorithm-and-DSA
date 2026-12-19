package com.example.learndsandalgorithm.domain.model

data class UserStats(
    val streakDays: Int? = 0,
    val totalXp: Int = 0,
    val completedLessons: Int = 0
)
