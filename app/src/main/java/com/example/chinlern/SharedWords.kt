package com.example.chinlern

import java.text.Normalizer

/** Card identity includes accepted answers; progress can also be shared across equivalent glosses. */
object SharedWords {
    data class Identity(val forms: List<String>, val pronunciation: String, val meanings: List<String>)

    fun identity(word: Word): Identity = word.learningIdentity

    internal fun buildIdentity(word: Word) = Identity(
        word.writtenForms.map { Normalizer.normalize(it, Normalizer.Form.NFC) }.distinct().sorted(),
        Normalizer.normalize(Answers.pronunciationKey(word), Normalizer.Form.NFC),
        word.meanings.map { Answers.meaning(Normalizer.normalize(it, Normalizer.Form.NFC)) }.distinct().sorted()
    )

    private data class Sense(val form: String, val reading: String, val gloss: String)
    private class Group(val identity: Identity, val senses: MutableSet<Sense>)

    /**
     * Require a common form, reading and sense across the whole group. A card with
     * several meanings must not bridge two otherwise unrelated groups.
     */
    internal fun progressIdentities(identities: Collection<Identity>): Map<Identity, Identity> {
        val bySense = mutableMapOf<Sense, MutableList<Group>>()
        return identities.distinct().sortedWith(compareBy<Identity> { it.meanings.size }
            .thenBy { it.forms.size }.thenBy { it.forms.joinToString("\u0000") }
            .thenBy { it.pronunciation }.thenBy { it.meanings.joinToString("\u0000") })
            .associateWith { identity ->
                val senses = identity.forms.flatMap { form ->
                    val reading = when (form to identity.pronunciation) {
                        "拜拜" to "bai4bai5" -> "bai4bai4"
                        "丽丽" to "li4li5" -> "li4li4"
                        "知道" to "zhi1dao5" -> "zhi1dao4"
                        else -> identity.pronunciation
                    }
                    glosses(form, identity.meanings).map { Sense(form, reading, it) }
                }.toMutableSet()
                val candidates = senses.flatMap { bySense[it].orEmpty() }.distinct()
                val group = candidates.singleOrNull()
                if (group == null) {
                    if (candidates.isNotEmpty()) senses.removeAll { bySense[it].orEmpty().isNotEmpty() }
                    val newGroup = Group(identity, senses)
                    senses.forEach { bySense.getOrPut(it) { mutableListOf() }.add(newGroup) }
                    identity
                } else {
                    (group.senses - senses).forEach { bySense.getValue(it).remove(group) }
                    group.senses.retainAll(senses)
                    group.identity
                }
            }
    }

    private val glossAliases = mapOf(
        "迪玛" to mapOf("дима (имя)" to "дима"),
        "玛莎" to mapOf("маша (имя)" to "маша"),
        "丽丽" to mapOf("лили (имя)" to "лили"),
        "华为" to mapOf("huawei (марка)" to "huawei", "хуавей" to "хуавэй"),
        "上网" to mapOf("выходить в интернет" to "заходить в интернет"),
        "看书" to mapOf("читать книгу" to "читать книги"),
        "教室" to mapOf("учебная аудитория" to "аудитория"),
        "帅" to mapOf("красивый (о мужчине)" to "красивый"),
        "一个" to mapOf("одна штука" to "один (с универсальным счетным словом)"),
        "粉笔" to mapOf("мел для письма" to "мел"),
        "刀笔" to mapOf("резец для письма на бамбуковых дощечках" to "резец для письма на бамбуке"),
        "在" to mapOf("показатель действия в процессе" to "в данный момент"),
        "本" to mapOf("счетное слово для книг, журналов и словарей" to "счетное слово для книг"),
        "了" to mapOf("конечная частица изменения ситуации" to "модальная частица")
    )

    private fun glosses(form: String, meanings: List<String>): List<String> {
        // Translated brand names may also contain the ordinary noun.
        if (form == "苹果" && "apple (марка)" in meanings) return listOf("apple (марка)")
        val aliases = glossAliases[form].orEmpty()
        val normalized = meanings.map { meaning ->
            val gloss = if (form == "一个" && meaning.startsWith("одна штука (")) "одна штука" else meaning
            aliases[gloss] ?: gloss
        }
        // Keep the book and classifier senses apart from root/origin.
        return if (form == "本" && "счетное слово для книг" in normalized)
            normalized - setOf("корень", "основа") else normalized
    }

    /** Inputs use relative queue positions. Never add duplicated counters or combine scheduler fields. */
    fun merge(states: List<Progress>): Progress? {
        val meaningful = states.filter { it.copy(nextAt = 0) != Progress() }
        if (meaningful.isEmpty()) return null
        if (meaningful.all { it == meaningful.first() }) return meaningful.first().copy()
        val scheduled = meaningful.filter { it.memory != null }
        val chosen = if (scheduled.isNotEmpty()) scheduled.maxWith(
            compareBy<Progress> { it.memory!!.updatedAt }.thenBy { it.memory!!.revision }
        ) else meaningful.maxWith(compareBy<Progress> { it.attempts }.thenBy { it.errors }
            .thenBy { !it.mastered }.thenBy { it.due }.thenBy { it.interval }.thenBy { it.streak })
        val history = meaningful.flatMap { it.memory?.history.orEmpty() }.distinctBy { it.id }
            .sortedWith(compareBy<Fsrs.Review> { it.at }.thenBy { it.id }).takeLast(Fsrs.HISTORY_LIMIT)
        val confusions = meaningful.flatMap { it.confusions.keys }.distinct().associateWith { form ->
            meaningful.maxOf { it.confusions[form] ?: 0 }
        }
        return chosen.copy(
            attempts = meaningful.maxOf { it.attempts }, errors = meaningful.maxOf { it.errors },
            nextAt = meaningful.maxOf { it.nextAt }, confusions = confusions,
            activity = StudyActivity.merge(meaningful.map { it.activity }),
            memory = chosen.memory?.let { memory -> memory.copy(history = history.filter { it.at <= memory.lastReview }) }
        )
    }
}
