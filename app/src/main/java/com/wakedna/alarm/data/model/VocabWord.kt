package com.wakedna.alarm.data.model

import kotlinx.serialization.Serializable

@Serializable
data class VocabWord(
    val word: String,
    val phonetic: String = "",
    val meaning: String
)
