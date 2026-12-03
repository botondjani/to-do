package io.github.botondjani.todo.capture

import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.ItemType
import io.github.botondjani.todo.data.ItemType.IDEA
import io.github.botondjani.todo.data.ItemType.TODO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Success criterion of phase 2: ≥ 90% of these sentences parse fully right. */
class ParserTest {
    private val now = LocalDateTime.of(2026, 11, 30, 10, 0) // Monday
    private val categories = listOf(
        Category(1, "Startupok", 0), Category(2, "Otthon", 0), Category(3, "Munka", 0),
        Category(4, "Edzés", 0), Category(5, "Balatonman 2027", 0),
    )

    private fun d(month: Int, day: Int, year: Int = 2026) = LocalDate.of(year, month, day)
    private fun t(hour: Int, minute: Int = 0) = LocalTime.of(hour, minute)

    private val cases = listOf(
        Parsed("Emailek kiküldése", TODO, 1, null, d(12, 4)) to "a startupok alatt új teendő, emailek kiküldése péntekig",
        Parsed("Fogorvos", date = d(12, 1), time = t(17), scheduled = true) to "holnap 5-kor fogorvos",
        Parsed("Számla befizetése", priority = 4, date = d(12, 1)) to "fontos: számla befizetése holnapig",
        Parsed("Rendrakás") to "rendrakás",
        Parsed("NFC-s edzésindító", IDEA) to "ötlet NFC-s edzésindító",
        Parsed("Megtanulni vitorlázni", IDEA) to "majd egyszer megtanulni vitorlázni",
        Parsed("Prezentáció", categoryId = 3, date = d(12, 1), time = t(9), scheduled = true) to "munkához: prezentáció kedden 9-kor",
        Parsed("Futás", categoryId = 4, date = d(12, 5), time = t(7), scheduled = true) to "edzés kategória futás szombaton reggel 7-kor",
        Parsed("Hívd fel anyát", date = d(11, 30), time = t(20), scheduled = true) to "este 8-kor hívd fel anyát",
        Parsed("Kávé", date = d(12, 1), time = t(8), scheduled = true) to "reggel 8-kor kávé",
        Parsed("Tárgyalás", date = d(11, 30), time = t(16, 30), scheduled = true) to "fél 5-kor tárgyalás",
        Parsed("Ajándékok", date = d(12, 15)) to "december 15-ig ajándékok",
        Parsed("Adóbevallás", date = d(1, 10, 2027)) to "jan. 10-én adóbevallás",
        Parsed("Születésnap", date = d(12, 11)) to "jövő pénteken születésnap",
        Parsed("Szerződés aláírása", priority = 5, date = d(11, 30)) to "nagyon fontos szerződés aláírása ma",
        Parsed("Autó szerviz", priority = 5) to "sürgős: autó szerviz",
        Parsed("Garázs kipakolása", priority = 2) to "ráér: garázs kipakolása",
        Parsed("Mosogatógép javítás", categoryId = 2) to "otthon: mosogatógép javítás",
        Parsed("Villanykörte", categoryId = 2) to "az otthoni listára villanykörte",
        Parsed("Úszóedzés", categoryId = 5) to "balatonman 2027 alá úszóedzés",
        Parsed("Biciklijavítás", date = d(12, 5)) to "hétvégén biciklijavítás",
        Parsed("Fodrász", date = d(12, 7)) to "jövő héten fodrász",
        Parsed("Orvos", date = d(12, 2), time = t(10), scheduled = true) to "holnapután 10-kor orvos",
        Parsed("Ebéd Petivel", date = d(11, 30), time = t(12), scheduled = true) to "délben ebéd Petivel",
        Parsed("Edzés", categoryId = 4, date = d(11, 30), time = t(17), scheduled = true) to "ötkor edzés",
        Parsed("Hívjam fel a bankot", date = d(12, 1)) to "emlékeztess hogy hívjam fel a bankot holnap",
        Parsed("Jelentés megírása", categoryId = 3, date = d(12, 3)) to "új feladat a munka alatt jelentés megírása csütörtökig",
        Parsed("Kiküldeni az ajánlatot", date = d(12, 4)) to "péntekig kell kiküldeni az ajánlatot",
        Parsed("Jóga", date = d(11, 30), time = t(17, 30), scheduled = true) to "17:30-kor jóga",
        Parsed("Megbeszélés", date = d(11, 30), time = t(17), scheduled = true) to "17 órakor megbeszélés",
        Parsed("Csomag átvétele", date = d(12, 3)) to "3 nap múlva csomag átvétele",
        Parsed("Fogorvos", date = d(12, 7)) to "egy hét múlva fogorvos",
        Parsed("Tej, kenyér, tojás") to "tej, kenyér, tojás",
        Parsed("Családi ebéd", date = d(12, 6)) to "vasárnap családi ebéd",
        Parsed("Heti tervezés", date = d(12, 7)) to "hétfőn heti tervezés",
        Parsed("Leadni a pályázatot", date = d(11, 30)) to "ma estig leadni a pályázatot",
        Parsed("Fogadóóra", date = d(12, 2), time = t(15), scheduled = true) to "szerdán délután 3-kor fogadóóra",
        Parsed("Befektetői email", categoryId = 1) to "a startupokhoz: befektetői email",
        Parsed("Pitch deck átnézése", priority = 4) to "Pitch deck átnézése fontos",
        Parsed("Majális", date = d(5, 1, 2027)) to "május 1-jén majális",
        Parsed("Interjú", date = d(11, 30), time = t(11), scheduled = true) to "tizenegy órakor interjú",
        Parsed("Repülőtér", date = d(12, 1), time = t(6), scheduled = true) to "kedden reggel 6-kor repülőtér",
        Parsed("Felhívni a szerelőt") to "felhívni a szerelőt",
        Parsed("Podcast a futásról", IDEA) to "ötlet: podcast a futásról",
        Parsed("Holnap", date = d(12, 1)) to "holnap",
        Parsed("Landing oldal", categoryId = 1) to "projekt startupok: landing oldal",
        Parsed("Hívd fel Marcit", date = d(11, 30), time = t(17), scheduled = true) to "hívd fel Marcit 5-kor",
        Parsed("Útlevél", date = d(2, 3, 2027)) to "február 3-ig útlevél",
        Parsed("Standup", categoryId = 3, date = d(12, 1), time = t(8, 15), scheduled = true) to "8:15-kor standup a munka alatt",
        Parsed("Polc felrakása", priority = 2) to "nem sürgős: polc felrakása",
        Parsed("Számla", date = d(12, 1), time = t(17)) to "holnap 5-ig számla",
        Parsed("Pályázat", date = d(12, 3), time = t(12)) to "csütörtökig 12-ig pályázat",
        Parsed("Bevásárlás", date = d(11, 30), time = t(18)) to "ma 18-ig bevásárlás",
    )

    @Test
    fun atLeast90Percent() {
        val failures = cases.mapNotNull { (expected, text) ->
            val actual = parse(text, categories, now)
            if (actual == expected) null else "\"$text\"\n  expected $expected\n  actual   $actual"
        }
        failures.forEach(::println)
        val rate = 1.0 - failures.size.toDouble() / cases.size
        println("Parser: ${cases.size - failures.size}/${cases.size} (${(rate * 100).toInt()}%)")
        assertTrue("${cases.size} cases, rate $rate", cases.size >= 50 && rate >= 0.9)
    }

    @Test
    fun appointmentGoesToScheduledDeadlineStays() {
        val appointment = parse("holnap 5-kor fogorvos", categories, now).toItem()
        assertTrue(appointment.scheduledAt == d(12, 1).atTime(17, 0) && appointment.deadlineDate == null)
        val deadline = parse("holnap 5-ig számla", categories, now).toItem()
        assertTrue(deadline.scheduledAt == null && deadline.deadlineTime == t(17))
    }

    /** "Tedd be a naptárba": the appointment goes into the calendar, the words not into the title. Otherwise it stays out. */
    @Test
    fun calendarOnlyWhenAsked() {
        val asked = parse("holnap 4-kor fogorvos, tedd be a naptárba", categories, now).toItem()
        assertEquals("Fogorvos", asked.title)
        assertTrue(asked.inCalendar && asked.scheduledAt == d(12, 1).atTime(16, 0))
        assertEquals("Fogorvos", parse("holnap 4-kor fogorvos és írd be a naptárba is", categories, now).toItem().title)
        assertTrue(!parse("holnap 4-kor fogorvos", categories, now).toItem().inCalendar)
        assertTrue(!parse("holnap 6-ig számla, tedd be a naptárba", categories, now).toItem().inCalendar) // a deadline is no appointment
    }

    @Test
    fun placeReminders() {
        val places = listOf(io.github.botondjani.todo.data.Place(1, "bolt", 0.0, 0.0), io.github.botondjani.todo.data.Place(2, "iroda", 0.0, 0.0))
        assertTrue(parse("ha a boltnál vagy vegyél tejet", categories, now, places) == Parsed("Vegyél tejet", placeId = 1))
        assertTrue(parse("tej a boltban", categories, now, places) == Parsed("Tej", placeId = 1))
        assertTrue(parse("az irodában nyomtatás holnap", categories, now, places) == Parsed("Nyomtatás", date = d(12, 1), placeId = 2))
        assertTrue(parse("boltos ötlet", categories, now, places).placeId == 1L) // suffix rule: accepted
        assertTrue(parse("tejet venni", categories, now, places).placeId == null)
    }

    @Test
    fun casingAndNames() {
        assertTrue(tidyTitle("ÓRATERV NYOMTATÁSA") == "Óraterv nyomtatása")
        val names = knowledgeNames("Panni a barátnőm. Bence a kollégám. Az óraterv neki kell.")
        assertTrue(names == listOf("Panni", "Bence"))
        assertTrue(tidyTitle("azonnal hívd fel", names) == "Azonnal hívd fel")
        assertTrue(tidyTitle("óraterv kinyomtatása panninak", names) == "Óraterv kinyomtatása Panninak")
        assertTrue(parse("holnap hívd fel bencét", categories, now, names = names).title == "Hívd fel Bencét")
    }

    @Test
    fun ideaHasNoDeadline() {
        val item = parse("ötlet holnap valami", categories, now).toItem()
        assertTrue(item.type == ItemType.IDEA && item.deadlineDate == null)
    }

    /** A time ("-kor") is an appointment, not a deadline. */
    @Test fun remindMeAtIsATime() {
        val p = parse("emlékeztess holnap 18-kor hogy fel kell hívnom Bencét", categories, now)
        assertEquals(d(12, 1), p.date)
        assertEquals(t(18), p.time)
        assertEquals(true, p.scheduled)
    }

    /** "Minden reggel emlékeztess…" is for before leaving: the morning checklist. */
    @Test fun everyMorningIsTheMorningList() {
        val p = parse("minden reggel emlékeztess hogy ki kell nyitni az adventi kalendáriumot", categories, now)
        assertTrue(p.morningList)
        assertTrue(p.title.contains("adventi kalendáriumot"))
    }

    /** A standing task with a time is a repeating todo. */
    @Test fun standingTaskEveryMorningAtNine() {
        val p = parse("minden reggel 9-re rakj be egy állandó feladatot levelek átnézése", categories, now)
        assertEquals(false, p.morningList)
        assertEquals(io.github.botondjani.todo.data.EVERY_DAY, p.repeatDays)
        assertEquals(t(9), p.time)
    }

    @Test fun everyMondayAtSeven() {
        val p = parse("minden hétfőn reggel 7-kor edzés", categories, now)
        assertEquals(1, p.repeatDays)
        assertEquals(t(7), p.time)
        assertEquals("Edzés", p.title)
    }

    @Test fun noteByVoice() {
        val p = parse("holnap fogorvos és megjegyzésbe tedd be hogy hozd a leleteket", categories, now)
        assertEquals("Fogorvos", p.title)
        assertEquals("Hozd a leleteket", p.note)
        assertEquals(d(12, 1), p.date)
        assertEquals("Hozd a leleteket", p.toItem().note)
        // The word alone in a title stays in the title.
        assertEquals("", parse("megjegyzések átnézése", categories, now).note)
    }
}
