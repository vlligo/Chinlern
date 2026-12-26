package com.example.chinlern

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chinlern.data.ProfileStorage
import com.example.chinlern.data.VocabularyReference
import com.example.chinlern.dictionary.DictionaryBookmarks
import com.example.chinlern.texts.TextImport
import com.example.chinlern.texts.TextLibrary
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Disposable emulator only. */
@RunWith(AndroidJUnit4::class)
class BackupStoreTest {
    @Test fun wholeLibraryMergesOfflineAndRepeatImportDoesNotDuplicateResults() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = ProfileStorage.open(context, "chinlearn_v1")
        prefs.edit().clear().commit()
        val original = StudyStore(context)
        original.engine.progress[Task("water", Skill.CHARACTER_MEANING).key] = Progress(attempts = 3, errors = 1, nextAt = 8)
        val first = original.activePackId
        original.importPack("Extra", original.words.take(2))
        original.choosePracticePacks(setOf(first, original.activePackId))
        val file = LibraryBackup.encode(LibraryBackup.Data(original.syncSnapshot(), original.practicePackIds))
        val source = original.syncSnapshot()
        prefs.edit().clear().commit()
        val target = StudyStore(context)
        target.syncAccess.disable()
        val baseline = target.syncBase
        val data = target.inspectBackup(file)
        target.importBackup(data)
        source.forEach { (id, pack) -> assertEquals(pack, target.syncSnapshot()[id]) }
        assertFalse(target.syncAccess.enabled)
        assertEquals(baseline, target.syncBase)
        val once = target.syncSnapshot()
        target.importBackup(data)
        assertEquals(once, target.syncSnapshot())
        assertEquals(once, StudyStore(context).syncSnapshot())
        val broken = data.copy(packs = data.packs.mapValues { (_, value) -> JSONObject(value).put("step", -1).toString() })
        assertTrue(runCatching { target.importBackup(broken) }.isFailure)
        assertEquals(once, target.syncSnapshot())
    }

    @Test fun fullRestoreRecoversTextsBookmarksSettingsAndAnUnfinishedSession() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = ProfileStorage.open(context, "chinlearn_v1")
        prefs.edit().clear().commit()
        val now = System.currentTimeMillis()
        val original = StudyStore(context, clock = { now })
        original.importPack("Personal", original.words.take(2))
        val word = original.words.first()
        val task = Task(word.id, Skill.CHARACTER_MEANING)
        val texts = original.textLibrary
        val first = texts.importText(TextImport.parse(
            """{"title":"Reading","source":"Book","text":"𠮷。行。","sentences":[{"text":"𠮷。","translation":"Первый."},{"text":"行。","translation":"Второй."}]}"""
        ))
        val selected = texts.select(first, 3, 4)
        texts.annotate(selected, VocabularyReference(original.activePackId, word.id))
        texts.choosePinyin(selected, "xíng")
        texts.saveReadingPosition(first, 3)
        val recall = original.textRecall.record(original.textRecall.add(selected), "review-1", Fsrs.Rating.GOOD, true)
        val second = texts.saveAnnotated("Edited", "{行|háng|ряд}。", "Book", first, "Новый перевод.")
        texts.readingStyle = TextLibrary.ReadingStyle(34, 12)
        texts.inlinePinyin = true
        val bookmark = DictionaryBookmarks.Reference("行", "行", "xing2")
        original.dictionaryBookmarks.toggle(bookmark)
        original.dailyNewWords = 10
        original.audioEnabled = false
        original.introduce(word)
        original.beginSession(minutes = true, focus = listOf(task))
        original.route = "quiz"
        original.current = task
        original.draft = "Черновик"
        original.strokes = "draft-strokes"
        val data = original.inspectBackup(original.exportBackup())

        prefs.edit().clear().commit()
        val later = now + 86_400_000L
        val target = StudyStore(context, clock = { later })
        val removed = target.textLibrary.save("Old local text", "你好。")
        target.textLibrary.saveReadingPosition(removed, 1)
        val localPacks = target.syncSnapshot()
        val profile = requireNotNull(data.profile)
        val broken = data.copy(profile = profile.copy(texts = profile.texts + ("broken" to "[]")))
        assertTrue(runCatching { target.restoreBackup(broken) }.isFailure)
        assertEquals(localPacks, target.syncSnapshot())
        assertEquals(listOf(removed), target.textLibrary.documents())

        target.restoreBackup(data)
        val reopened = StudyStore(context, clock = { later })
        assertEquals(data.packs, reopened.syncSnapshot())
        assertEquals(data.practicePacks, reopened.practicePackIds)
        assertEquals(original.activePackId, reopened.activePackId)
        assertEquals(profile.texts, reopened.savedTextSyncSnapshot())
        assertEquals(listOf(first, second), reopened.textLibrary.revisions(first.id))
        assertEquals(0, reopened.textLibrary.readingPosition(removed))
        assertEquals(listOf(recall), reopened.textRecall.queue().targets)
        assertEquals(listOf(bookmark), reopened.dictionaryBookmarks.all())
        assertTrue(reopened.textLibrary.inlinePinyin)
        assertEquals(TextLibrary.ReadingStyle(34, 12), reopened.textLibrary.readingStyle)
        assertEquals(10, reopened.dailyNewWords)
        assertFalse(reopened.audioEnabled)
        assertFalse(reopened.needsPreview(word))
        assertEquals(task, reopened.current)
        assertEquals(original.draft, reopened.draft)
        assertEquals(original.strokes, reopened.strokes)
        assertEquals(later + 300_000L, reopened.session.getLong("until"))
    }

    @Test fun mergeKeepsLocalTextsAndLinksIncomingAnnotationsToTheConflictingPackCopy() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = ProfileStorage.open(context, "chinlearn_v1")
        prefs.edit().clear().commit()
        val original = StudyStore(context)
        original.renamePack("Incoming pack")
        val first = original.textLibrary.save("Incoming text", "水。")
        val reference = VocabularyReference(original.activePackId, original.words.first().id)
        original.textLibrary.annotate(original.textLibrary.select(first, 0, 1), reference)
        val bookmark = DictionaryBookmarks.Reference("水", "水", "shui3")
        original.dictionaryBookmarks.toggle(bookmark)
        val data = original.inspectBackup(original.exportBackup())

        prefs.edit().clear().commit()
        val target = StudyStore(context)
        val local = target.textLibrary.save("Local text", "山。")
        val merged = target.importBackup(data)
        val copyId = merged.packCopies.getValue(reference.packId)
        assertEquals(listOf(first, local), target.textLibrary.documents())
        assertEquals(listOf(bookmark), target.dictionaryBookmarks.all())
        val texts = target.savedTextSyncSnapshot()
        val links = JSONArray(texts.getValue(first.id)).getJSONObject(0).getJSONObject("annotations")
        val link = links.getJSONObject(links.keys().asSequence().single())
        assertEquals(copyId, link.getString("packId"))
        assertEquals(reference.wordId, link.getString("wordId"))
        target.importBackup(data)
        assertEquals(texts, target.savedTextSyncSnapshot())
        assertEquals(listOf(bookmark), target.dictionaryBookmarks.all())
    }
}
