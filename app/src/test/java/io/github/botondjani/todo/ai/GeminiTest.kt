package io.github.botondjani.todo.ai

import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.Item
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

// Robolectric only for a real org.json.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GeminiTest {
    private val categories = listOf(Category(1, "Otthon", 0), Category(2, "Startupok", 0))
    private val now = LocalDateTime.of(2026, 11, 30, 10, 0)

    private fun response(json: String) = JSONObject()
        .put("candidates", org.json.JSONArray().put(JSONObject().put("content", JSONObject().put("parts", org.json.JSONArray().put(JSONObject().put("text", json))))))
        .toString()

    @Test fun promptHasContext() {
        val p = prompt(Item(title = "x", rawText = "holnap rendrakás"), categories, now)
        assertTrue(p.contains("Otthon, Startupok") && p.contains("holnap rendrakás") && p.contains("2026-11-30 (hétfő)"))
    }

    @Test fun requestAsksForJson() {
        val config = JSONObject(requestBody("hi")).getJSONObject("generationConfig")
        assertEquals("application/json", config.getString("responseMimeType"))
        val schema = config.getJSONObject("responseJsonSchema")
        assertEquals("object", schema.getString("type"))
        assertEquals("[\"string\",\"null\"]", schema.getJSONObject("properties").getJSONObject("scheduled_at").getJSONArray("type").toString())
    }

    @Test fun picksNewestStableFlashLite() {
        val list = """{"models":[
            {"name":"models/gemini-2.5-flash-lite","supportedGenerationMethods":["generateContent"]},
            {"name":"models/gemini-3.5-flash-lite","supportedGenerationMethods":["generateContent","countTokens"]},
            {"name":"models/gemini-3.8-flash-lite-tts","supportedGenerationMethods":["generateContent"]},
            {"name":"models/gemini-3.1-flash-lite-preview","supportedGenerationMethods":["generateContent"]},
            {"name":"models/gemini-3.5-flash","supportedGenerationMethods":["generateContent"]},
            {"name":"models/gemini-4-flash-lite","supportedGenerationMethods":["embedContent"]}
        ]}"""
        assertEquals("gemini-3.5-flash-lite", pickModel(list))
        assertNull(pickModel("""{"models":[]}"""))
    }

    @Test fun triesTheNextModelOnlyWhenOneIsMissing() {
        val tried = mutableListOf<String>()
        val (model, answer) = firstAvailable(listOf("a", "b", "c")) { m ->
            tried += m
            if (m == "a") throw AiRejected(404, "nincs") else "ok:$m"
        }
        assertEquals("b" to "ok:b", model to answer)
        assertEquals(listOf("a", "b"), tried)
        // A blocked or bad key is not "missing": no point trying others.
        val error = runCatching { firstAvailable(listOf("a", "b")) { throw AiRejected(403, "blocked") } }.exceptionOrNull()
        assertEquals(403, (error as AiRejected).code)
    }

    @Test fun modelSettingIsForgiving() {
        assertEquals("gemini-3.5-flash-lite", normalizeModel(" Gemini 3.5 Flash-Lite "))
        assertEquals("gemini-2.5-flash-lite", normalizeModel("models/gemini-2.5-flash-lite"))
        assertNull(normalizeModel(""))
        assertNull(normalizeModel("AIzaSy…kulcs/valami"))
    }

    @Test fun badModelNameMovesOnToTheNext() {
        val (model, _) = firstAvailable(listOf("rossz nev", "gemini-3.5-flash-lite")) { m ->
            if (m == "rossz nev") throw AiRejected(400, "GenerateContentRequest.model: unexpected model name format") else "ok"
        }
        assertEquals("gemini-3.5-flash-lite", model)
    }

    @Test fun oneRecordingSeveralThings() {
        val (transcript, items) = parseAudioAnswer(
            """{"transcript":"Panninak még ma este ki kell nyomtatni az óratervet, aztán holnap mindenképp el kell vinni neki",
               "items":[
                 {"kind":"todo","title":"Óraterv kinyomtatása Panninak","deadline_date":"2026-11-30","deadline_time":"21:00","priority":5,"remind_at":null},
                 {"kind":"checklist","title":"Óraterv Panninak","deadline_date":"2026-12-01"}]}""",
        )
        assertTrue(transcript.startsWith("Panninak"))
        assertEquals(listOf("todo", "checklist"), items.map { it.kind })
        assertEquals(LocalTime.of(21, 0), items[0].result.deadlineTime)
        assertEquals(LocalDate.of(2026, 12, 1), items[1].result.deadlineDate)
    }

    @Test fun voiceCanChangeAnExistingTodo() {
        val open = listOf(Item(id = 7, title = "Óraterv kinyomtatása", scheduledAt = now.plusHours(3)))
        val habits = listOf(io.github.botondjani.todo.data.Habit(3, "Edzés"))
        val p = audioPrompt(categories, now, "", VoiceData(open, habits))
        assertTrue(p.contains("7 | Óraterv kinyomtatása | időpont") && p.contains("3 | Edzés"))
        val (_, items) = parseAudioAnswer(
            """{"transcript":"az óratervnek adj holnapi határidőt és tedd az otthonhoz, a számlát meg befizettem",
               "items":[{"kind":"edit","target_id":7,"title":null,"category":"Otthon","deadline_date":"2026-12-01"},
                        {"kind":"done","target_id":9},{"kind":"delete","target_id":11},{"kind":"habit_done","target_id":3}],
               "reply":null}""",
        )
        assertEquals(listOf(7L, 9L, 11L, 3L), items.map { it.targetId })
        val edited = applyEdit(open[0], items[0].result, categories)
        assertEquals("Óraterv kinyomtatása", edited.title) // not renamed
        assertEquals(1L, edited.categoryId)
        assertEquals(LocalDate.of(2026, 12, 1), edited.deadlineDate)
        assertEquals(open[0].scheduledAt, edited.scheduledAt) // deadline and appointment are separate: the time stays
        assertEquals(3, edited.priority) // untouched
    }

    @Test fun questionsGetAnAnswer() {
        val answer = parseAudioAnswer("""{"transcript":"mi van holnap?","items":[],"reply":"Holnap 10-kor fogorvos."}""")
        assertEquals("Holnap 10-kor fogorvos.", answer.reply)
        assertTrue(answer.items.isEmpty())
    }

    @Test fun speechModelGetsHungarianAndNames() {
        val body = JSONObject(transcribeBody(ByteArray(4), listOf("Panni", "Startupok", "Panni")))
        assertEquals(TRANSCRIBE_MODEL, body.getString("model"))
        val config = body.getJSONObject("generation_config").getJSONObject("transcription_config")
        assertEquals("hu-HU", config.getJSONArray("language_codes").getString(0))
        assertEquals(2, config.getJSONArray("custom_vocabulary").length())
        assertFalse(config.has("mode")) // verbatim: "töröld a…" must reach the assistant, not edit the transcript
        assertEquals("audio", body.getJSONArray("input").getJSONObject(0).getString("type"))
    }

    @Test fun transcriptFromEitherAnswerShape() {
        assertEquals("holnap Panninak", parseTranscript("""{"output_text":" holnap Panninak "}"""))
        assertEquals("holnap Panninak", parseTranscript("""{"status":"completed","steps":[{"content":[{"type":"text","text":"holnap Panninak"}]}]}"""))
        assertEquals("", parseTranscript("""{"status":"completed","steps":[]}"""))
    }

    @Test fun transcriptGoesIntoThePrompt() {
        val p = audioPrompt(categories, now, "", VoiceData(), heard = "holnap panninak óraterv")
        assertTrue(p.contains("gépi leirat: \"holnap panninak óraterv\"") && !p.contains("csatolt"))
    }

    @Test fun settingsAndKnowledgeByVoice() {
        val answer = parseAudioAnswer(
            """{"transcript":"kapcsold ki az esti értesítést és jegyezd meg, hogy Bence a kollégám",
               "items":[{"kind":"knowledge","title":"Bence a kollégám."}],
               "settings":[{"name":"evening","on":false,"time":null},{"name":"bogus"}]}""",
        )
        assertEquals(listOf(SettingChange("evening", on = false)), answer.settings) // unknown names dropped
        assertEquals("knowledge", answer.items.single().kind)
    }

    @Test fun onlyMatchingPassagesGoIntoThePrompt() {
        val data = VoiceData(
            settings = io.github.botondjani.todo.notify.NotifySettings(),
            docTitles = listOf("Órarend"),
            passages = listOf(io.github.botondjani.todo.data.Passage("Órarend", "Panni órái kedden.")),
        )
        val p = audioPrompt(categories, now, "", data, heard = "mikor van Panni órája")
        assertTrue(p.contains("Dokumentumaim a tudásban: Órarend") && p.contains("Panni órái kedden.") && p.contains("esti emlékeztető 22:00"))
    }

    @Test fun habitAndTargetTitle() {
        val answer = parseAudioAnswer(
            """{"transcript":"a futás legyen szokás heti háromszor","items":[{"kind":"habit","title":"Futás","target_id":4,
               "target_title":"Futás","habit_frequency":"weekly","times_per_week":3,"days":[]}]}""",
        )
        val item = answer.items.single()
        assertEquals("Futás", item.targetTitle)
        assertEquals(HabitSpec("weekly", 3, emptyList()), item.habit)
    }

    @Test fun categoryByCloseName() {
        assertEquals(1L, findCategory("otthoni", categories)?.id)
        assertEquals(2L, findCategory("startupok", categories)?.id)
        assertNull(findCategory("Munka", categories))
    }

    @Test fun repeatingTodo() {
        val item = parseAudioAnswer(
            """{"transcript":"minden reggel emlékeztess, hogy nyissam ki az adventi kalendáriumot","items":[{"kind":"todo",
               "title":"Adventi kalendárium kinyitása","repeat_days":[1,2,3,4,5,6,7],"repeat_until":"2026-12-24","remind_at":"2026-12-02T08:00"}]}""",
        ).items.single()
        assertEquals(0b1111111, item.repeatDays)
        assertEquals(LocalDate.of(2026, 12, 24), item.repeatUntil)
    }

    @Test fun stepsAndAQuestionBack() {
        val shopping = parseAudioAnswer(
            """{"transcript":"bevásárlás: tej, kenyér","items":[{"kind":"todo","title":"Bevásárlás","steps":["Tej","Kenyér"," "]}]}""",
        ).items.single()
        assertEquals(listOf("Tej", "Kenyér"), shopping.steps)
        val asked = parseAudioAnswer("""{"transcript":"töröld az orvost","items":[],"question":"A fogorvosra vagy a bőrgyógyászra gondolsz?"}""")
        assertEquals("A fogorvosra vagy a bőrgyógyászra gondolsz?", asked.question)
    }

    @Test fun photoAndFollowUpPrompts() {
        assertTrue(audioPrompt(categories, now, "", VoiceData(), photo = true).contains("A csatolt képen"))
        val followUp = audioPrompt(categories, now, "", VoiceData(), heard = "a fogorvost", history = "Ezt mondtam: \"töröld az orvost\"")
        assertTrue(followUp.contains("Előzmény") && followUp.contains("töröld az orvost") && followUp.contains("a fogorvost"))
    }

    @Test fun noteAndLocation() {
        val item = parseAudioAnswer(
            """{"transcript":"holnap fogorvos a Bécsi út 12-ben és megjegyzésbe tedd be hogy hozd a leleteket",
               "items":[{"kind":"todo","title":"Fogorvos","note":"Hozd a leleteket","location":"Bécsi út 12"}]}""",
        ).items.single()
        assertEquals("Hozd a leleteket", item.note)
        assertEquals("Bécsi út 12", item.location)
    }

    /** "Mit kell ma csinálnom?" gets today's list worked out: tomorrow's and done ones apart. */
    @Test fun todayTomorrowAndDoneAreSeparate() {
        val data = VoiceData(
            items = listOf(Item(id = 1, title = "Számla", deadlineDate = now.toLocalDate()), Item(id = 2, title = "Óraterv", deadlineDate = now.toLocalDate().plusDays(1))),
            doneToday = listOf(Item(id = 3, title = "Bevásárlás")),
        )
        val p = audioPrompt(categories, now, "", data)
        val today = p.substringAfter("MÁRA").substringBefore("HOLNAPRA")
        assertTrue(today.contains("Számla") && !today.contains("Óraterv") && !today.contains("Bevásárlás"))
        assertTrue(p.substringAfter("HOLNAPRA").substringBefore("MA MÁR KÉSZ").contains("Óraterv"))
        assertTrue(p.substringAfter("MA MÁR KÉSZ").contains("Bevásárlás"))
    }

    @Test fun keepTheRecordingWhenAsked() {
        assertTrue(parseAudioAnswer("""{"transcript":"holnap fogorvos, ezt mentsd el","items":[],"keep_audio":true}""").keepAudio)
        assertEquals(false, parseAudioAnswer("""{"transcript":"holnap fogorvos","items":[]}""").keepAudio)
    }

    @Test fun sharedTextAndTodaysMorningList() {
        val shared = audioPrompt(categories, now, "", VoiceData(), heard = "https://example.com/cikk", shared = true)
        assertTrue(shared.contains("Ezt osztottam meg"))
        val keys = io.github.botondjani.todo.data.ChecklistItem(5, "Kulcs", daily = true)
        val p = audioPrompt(categories, now, "", VoiceData(checklist = listOf(keys), checklistTicked = setOf(5)))
        assertTrue(p.contains("5 | Kulcs | minden nap | ma: megvan"))
    }

    /** Gemini may mark a todo quick; a "Gyors" set by hand stays. */
    @Test fun quickTodos() {
        val r = parseAudioAnswer("""{"transcript":"ki kell venni a pénzt a perselyből","items":[{"kind":"todo","title":"Pénz kivétele a perselyből","quick":true}]}""")
            .items.single().result
        assertEquals(true, r.quick)
        assertEquals(true, applyResult(Item(title = "Pénz", rawText = "…"), r, categories).quick)
        assertEquals(true, applyResult(Item(title = "Pénz", quick = true), r.copy(quick = false), categories).quick) // by hand wins
        assertEquals(false, applyEdit(Item(title = "Pénz", quick = true), r.copy(quick = false), categories).quick) // "ez nem gyors"
        // Gemini didn't say: the verbs decide ("megkérdezni" is a few minutes).
        assertEquals(true, applyResult(Item(title = "x", rawText = "…"), r.copy(title = "Mama megkérdezése a nyárról", quick = null), categories).quick)
    }

    /** Into the calendar only when asked; an appointment alone stays out. */
    @Test fun calendarOnlyWhenAsked() {
        val asked = parseAudioAnswer("""{"transcript":"holnap 4-kor fogorvos, tedd be a naptárba","items":[{"kind":"todo","title":"Fogorvos","scheduled_at":"2026-12-04T16:00","calendar":true}]}""")
            .items.single().result
        assertEquals(true, applyResult(Item(title = "Fogorvos", rawText = "…"), asked, categories).inCalendar)
        assertEquals(false, applyResult(Item(title = "Fogorvos", rawText = "…"), asked.copy(calendar = null), categories).inCalendar)
        assertEquals(false, applyEdit(Item(title = "Fogorvos", inCalendar = true), asked.copy(calendar = false), categories).inCalendar) // "vedd ki a naptárból"
        assertEquals(true, applyEdit(Item(title = "Fogorvos", inCalendar = true), asked.copy(calendar = null), categories).inCalendar) // not said: stays
    }

    /** „Rakd át holnapra”: the day changes, the time stays; a deadline moves, an undated one gets one. */
    @Test fun moveToAnotherDay() {
        val r = parseAudioAnswer("""{"transcript":"rakd át holnapra","items":[{"kind":"edit","target_id":1,"move_to":"2026-12-04"}]}""")
            .items.single().result
        val tomorrow = LocalDate.of(2026, 12, 4)
        assertEquals(tomorrow.atTime(16, 0), applyEdit(Item(title = "Fogorvos", scheduledAt = LocalDateTime.of(2026, 12, 3, 16, 0)), r, categories).scheduledAt)
        val deadline = applyEdit(Item(title = "Számla", deadlineDate = LocalDate.of(2026, 12, 3), deadlineTime = LocalTime.of(18, 0)), r, categories)
        assertEquals(tomorrow to LocalTime.of(18, 0), deadline.deadlineDate to deadline.deadlineTime)
        assertEquals(tomorrow, applyEdit(Item(title = "Rendrakás"), r, categories).deadlineDate)
        // Gemini also giving the same day as a deadline doesn't add one to an appointment.
        assertNull(applyEdit(Item(title = "Fogorvos", scheduledAt = LocalDateTime.of(2026, 12, 3, 16, 0)), r.copy(deadlineDate = tomorrow), categories).deadlineDate)
    }

    @Test fun knowledgeGoesIntoThePrompt() {
        val p = prompt(Item(title = "x", rawText = "panninak nyomtatás"), categories, now, "Panni a barátnőm.")
        assertTrue(p.contains("Panni a barátnőm.") && p.contains("SOHA nem csupa nagybetű"))
    }

    @Test fun errorsAreReadable() {
        assertEquals("Gemini-hiba (404): models/x is not found", geminiErrorText(AiRejected(404, "models/x is not found")))
        assertTrue(geminiErrorText(java.io.IOException("timeout")).startsWith("Nem értem el a Geminit: timeout"))
        val blocked = AiRejected(403, "Requests to this API generativelanguage.googleapis.com method ...GenerateContent are blocked.")
        assertTrue(geminiErrorText(blocked).startsWith("A kulcs nincs engedélyezve a Gemini API-hoz"))
    }

    @Test fun parsesAnswer() {
        val r = parseResponse(response("""{"title":"Rendrakás","category":"Otthon","priority":null,"deadline_date":"2026-12-01","deadline_time":null,"scheduled_at":null}"""))
        assertEquals("Otthon", r.category)
        assertEquals(LocalDate.of(2026, 12, 1), r.deadlineDate)
        assertNull(r.priority)
        assertNull(r.scheduledAt)
    }

    @Test fun stepsPromptAndAnswer() {
        val p = stepsPrompt("Balatonman 2027", LocalDate.of(2027, 7, 1), listOf("Úszóbérlet"), LocalDate.of(2026, 11, 30))
        assertTrue(p.contains("Balatonman 2027") && p.contains("Úszóbérlet") && p.contains("2027-07-01"))
        assertEquals(listOf("Edzésterv", "Bringa szerviz"), parseSteps(response("""{"steps":["Edzésterv"," Bringa szerviz",""]}""")))
    }

    @Test fun clearCategoryIsApplied() {
        val r = AiResult("Rendrakás", "otthon", null, null, null, null)
        val out = applyResult(Item(title = "Rendrakás", aiPending = true), r, categories)
        assertEquals(1L, out.categoryId)
        assertFalse(out.aiPending)
    }

    @Test fun unsureOrUnknownStaysInInbox() {
        val unsure = applyResult(Item(title = "x", aiPending = true), AiResult("x", null, null, null, null, null), categories)
        val unknown = applyResult(Item(title = "x", aiPending = true), AiResult("x", "Munka", null, null, null, null), categories)
        assertNull(unsure.categoryId)
        assertNull(unknown.categoryId)
        assertFalse(unsure.aiPending)
    }

    @Test fun neverOverridesWhatIsSet() {
        val item = Item(title = "x", categoryId = 2, deadlineDate = LocalDate.of(2026, 12, 4), priority = 5, rawText = "...", aiPending = true)
        val r = AiResult("y", "Otthon", 1, LocalDate.of(2026, 12, 1), null, null) // a time would be added: deadline and appointment are separate
        val out = applyResult(item, r, categories)
        assertEquals(item.copy(aiPending = false), out)
    }

    @Test fun spokenItemGetsWhatRulesMissed() {
        val item = Item(title = "Fogorvos", rawText = "fogorvos holnap délután ötkor", aiPending = true)
        val r = AiResult("Fogorvos", null, 4, null, null, LocalDateTime.of(2026, 12, 1, 17, 0))
        val out = applyResult(item, r, categories)
        assertEquals(LocalDateTime.of(2026, 12, 1, 17, 0), out.scheduledAt)
        assertEquals(4, out.priority)
    }

    @Test fun deadlineAndAppointmentAreSeparate() {
        val item = Item(title = "Óraterv", rawText = "péntekig le kell adni, csütörtök 5-kor átnézzük", aiPending = true)
        val r = AiResult("Óraterv", null, null, LocalDate.of(2026, 12, 4), null, LocalDateTime.of(2026, 12, 3, 17, 0))
        val out = applyResult(item, r, categories)
        assertEquals(LocalDate.of(2026, 12, 4), out.deadlineDate)
        assertEquals(LocalDateTime.of(2026, 12, 3, 17, 0), out.scheduledAt)
    }

    @Test fun typedItemOnlyGetsCategory() {
        val r = AiResult("x", "Otthon", 5, LocalDate.of(2026, 12, 1), LocalTime.NOON, null)
        val out = applyResult(Item(title = "Mosogatás", aiPending = true), r, categories)
        assertEquals(Item(title = "Mosogatás", categoryId = 1).copy(createdAt = out.createdAt), out)
    }
}
