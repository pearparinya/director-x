package com.pearparinya.automovie

import java.util.Locale

/** Local retrieval of source excerpts. No embeddings, inferred facts or network requests. */
internal object IntelligenceMemory {
    data class Entry(val project: String, val id: String, val text: String)
    private fun terms(value: String): Set<String> {
        val normalized = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFC).lowercase(Locale.ROOT).trim()
        val iterator = java.text.BreakIterator.getWordInstance(Locale.forLanguageTag("th-TH"))
        iterator.setText(normalized)
        val result = linkedSetOf<String>()
        var start = iterator.first()
        var end = iterator.next()
        while (end != java.text.BreakIterator.DONE) {
            val word = normalized.substring(start, end).trim()
            if (word.any { it.isLetterOrDigit() }) result.add(word)
            start = end
            end = iterator.next()
        }
        return result
    }

    fun retrieve(project: String, query: String, entries: List<Entry>, limit: Int = 6, maxChars: Int = 4000): List<Entry> {
        require(project.isNotBlank() && limit >= 0 && maxChars >= 0)
        val words = terms(query)
        if (words.isEmpty() || limit == 0 || maxChars == 0) return emptyList()
        // Resolve revisions before ranking. A blank latest revision is a deletion,
        // not permission to resurrect an earlier matching excerpt.
        val latest = entries.withIndex()
            .filter { it.value.project == project && it.value.id.isNotBlank() }
            .associateBy { it.value.id }
        val ranked = latest.values.filter { it.value.text.isNotBlank() }
            .map { row -> Triple(row.index, row.value, terms(row.value.text).intersect(words).size) }
            .filter { it.third > 0 }
            .sortedWith(compareByDescending<Triple<Int, Entry, Int>> { it.third }.thenByDescending { it.first })
        var remaining = maxChars
        return buildList {
            for ((_, entry, _) in ranked) {
                if (size >= limit || remaining <= 0) break
                val cost = entry.text.length + if (isEmpty()) 0 else 1
                if (cost > remaining) continue
                add(entry)
                remaining -= cost
            }
        }
    }
}
