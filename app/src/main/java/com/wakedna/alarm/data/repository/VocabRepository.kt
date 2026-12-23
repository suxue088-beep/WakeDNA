package com.wakedna.alarm.data.repository

import android.content.Context
import com.wakedna.alarm.data.model.VocabWord
import kotlinx.serialization.json.Json

class VocabRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var cachedWords: List<VocabWord>? = null

    fun loadWords(): List<VocabWord> {
        cachedWords?.let { return it }
        val loaded = runCatching {
            context.assets.open("cet4_words.json").bufferedReader().use { reader ->
                json.decodeFromString<List<VocabWord>>(reader.readText())
            }
        }.getOrElse { fallbackWords() }
        val safeList = if (loaded.size >= 4) loaded else fallbackWords()
        cachedWords = safeList
        return safeList
    }

    private fun fallbackWords(): List<VocabWord> = listOf(
        VocabWord("abandon", "/əˈbændən/", "v. 放弃；抛弃"),
        VocabWord("accurate", "/ˈækjərət/", "adj. 准确的；精确的"),
        VocabWord("benefit", "/ˈbenɪfɪt/", "n. 利益；v. 受益"),
        VocabWord("crucial", "/ˈkruːʃl/", "adj. 至关重要的"),
        VocabWord("persist", "/pəˈsɪst/", "v. 坚持；持续")
    )
}
