# Személyes to-do app – projektleírás

## 1. Mi ez?

Egy csak saját használatra készülő, natív Android app (APK). Teendőket, szokásokat és nagy célokat kezel egy helyen. A fő szempont a **súrlódásmentes, gyors rögzítés**, elsősorban hanggal. Offline működik, az AI (Gemini) csak ott kapcsol be, ahol valódi értéket ad, és ilyenkor is van offline tartalék megoldás.

**Alapelvek**
- **2 mozdulat a rögzítésig:** widget, gyorsgomb vagy értesítés, aztán beszéd.
- **Ne legyen idegesítő:** kevés értesítés, csendes órák, nincs automatikus napi beosztás.
- **Offline az első:** minden funkció működik net nélkül. Ami netet igényel (AI, naptárszinkron), az sorba áll, és később lefut.
- **Én döntök:** az app javasol, de nem dönt helyettem.

---

## 2. Elemtípusok

| Típus | Leírás | Példa |
|---|---|---|
| **Teendő** | Egyszeri feladat. Opcionálisan kategóriája, határideje, konkrét időpontja, helyszíne, becsült időtartama és időmérője is lehet. | „Emailek kiküldése” (Startupok, péntekig) |
| **Szokás** | Ismétlődő cél gyakorisággal, opcionális időméréssel. | „Edzés – heti 3×, időméréssel” |
| **Nagy cél** | Külön rögzített, hosszabb távú cél. Mérföldkövei és hozzá kapcsolt teendői vannak, ezeket kézzel adom hozzá. | „Balatonman 2027” |
| **Ötlet / „majd egyszer”** | Nem igazi teendő, külön listán él, nincs határideje. | „NFC-s edzésindító” |

---

## 3. Funkciók

### 3.1 Gyors rögzítés (hang az első)
- **Belépési pontok:**
  - kezdőképernyő-widget mikrofon gombbal;
  - gyorsbeállítások csempe (a lehúzható panelen, zárolt képernyőről is);
  - az app főképernyőjén lebegő mikrofon gomb;
  - szöveges bevitel.
- **Beszédfelismerés:**
  - *Online:* a hangot a Gemini kapja meg, és egy lépésben leírja és strukturálja (típus, cím, kategória, határidő, időpont, prioritás, helyszín). Szabad beszédet is ért, például: „a startupok alatt új teendő, emailek kiküldése péntekig”.
  - *Offline:* az Android beépített (letöltött magyar csomagos) beszédfelismerője ír le, utána szabályalapú értelmező dolgozik kulcsszavakkal („projekt/kategória”, „holnap”, „péntekig”, „5-kor”, „fontos”). Amit nem ért, azt üresen hagyja.
- **Gyorskártya:** rögzítés után 3 másodpercig látszik egy kártya az értelmezett mezőkkel. Ha nem nyúlok hozzá, automatikusan ment. Egy koppintással szerkeszthető, egy húzással elvethető.

### 3.2 Kategóriák és automatikus kategorizálás
- Saját kategóriák (projektek) színnel és ikonnal.
- A kategória nélkül rögzített elemeket a Gemini **automatikusan besorolja**, ha egyértelmű (például „rendrakás” → Otthon). **Ha nem egyértelmű, nem sorol be**, és az elem a **Beérkezett** fülön marad.
- Offline rögzített elemek: a besorolás akkor fut le, amikor újra van net.

### 3.3 Prioritás
- Skála: **1–5, ahol az 5 a legfontosabb.** Én állítom be.
- **A prioritás automatikusan nő, ahogy közeledik a határidő** (a megjelenített prioritás így számolódik):
  - ≤ 3 nap a határidőig: +1;
  - ≤ 1 nap: +2;
  - lejárt: 5.
  - A maximum mindig 5. Az eredeti, általam beállított érték megmarad.

### 3.4 Időzítés, helyszín, időmérés
- **Határidő:** dátum, opcionálisan órával.
- **Konkrét időpont:** ez **bekerül a Google Naptárba**. Az Android naptár-szolgáltatásán keresztül írja be, így net nélkül is rögzül, és szinkronizál, amint van net.
- **Helyszín:** helyalapú emlékeztető, amikor odaérek („ha a boltnál vagy”).
- **Időmérő:** teendőhöz és szokáshoz is indítható és megállítható. A mért időt az elem eltárolja, a heti összegzés pedig összesíti.

### 3.5 Szokások
- Gyakoriság: napi, heti N×, adott napokon.
- Pipálással vagy időméréssel teljesíthető. Látszik a heti haladás (pl. 2/3) és a sorozat (streak).

### 3.6 Nagy célok
- Külön nézet. Cél → mérföldkövek → hozzájuk kapcsolt teendők, mindezt kézzel rögzítem.
- Opcionális **„Javasolj lépéseket” gomb** (Gemini): csak kérésre fut, a javaslatokat egyenként fogadom el.
- A teljesített cél a **Trófeafalra** kerül.

### 3.7 Kezdőképernyő („Ma”)
- A mai és lejárt teendők a megjelenített prioritás szerint rendezve, alattuk a mai szokások.
- **„Ma jól megcsinálható”** blokk, legfeljebb 3 javaslattal, értesítés nélkül. Szabályalapú: összeveti a naptárban lévő szabad időt a teendők becsült időtartamával, a prioritással és a helyszínnel. Csak javasol, nem oszt be.

### 3.8 Értesítések
- **Gombok minden értesítésen:** Kész, Később, Holnap.
- **Halasztás-figyelés:** a **3. halasztás után** az app rákérdez. Opciók: *Bontsd kisebbre*, *Későbbre*, *Töröld*.
- **Némítás:** kézi némítás (1 órára, ma estig, bekapcsolásig), plusz beállítható automatikus csendes órák (pl. éjjel, munkaidő).

### 3.9 Heti összegzés
- Adott napon és időpontban értesít, az összegző nézet magát a review-t vezeti végig.
- Tartalma:
  - elvégzett teendők;
  - szokások teljesítése;
  - mért idő kategóriánként;
  - a jövő hét legnagyobb prioritása, ezt én állítom be;
  - a Beérkezett fül kiürítése.
- Gamifikáció: összegző üzenet, „legjobb hetem” rekord.
- Opcionálisan a Gemini 2–3 mondatos szöveges összefoglalót ír.

### 3.10 Gamifikáció
- Rövid sikerüzenet és animáció, amikor egy elemet készre jelölök.
- Sorozatok (streak) a szokásoknál.
- **Trófeafal:** teljesített nagy célok és rekordok dátummal.

### 3.11 Megosztás
- Bármely lista (kategória, Ma, heti összegzés) **letisztult képként** exportálható, és az Android megosztás menüjén keresztül küldhető.

---

## 4. Nézetek

1. **Ma**: kezdőképernyő
2. **Összes**: minden aktív elem, szűrhető
3. **Kategóriák**: kategóriánkénti külön nézet
4. **Beérkezett**: kategória nélküli elemek
5. **Szokások**
6. **Célok**
7. **Ötletek**
8. **Trófeafal**
9. **Heti összegzés**
10. **Beállítások**: kategóriák, csendes órák, Gemini API-kulcs, heti összegzés időpontja

---

## 5. AI (Gemini) szerepe

A legolcsóbb, mindenkori Gemini Flash-Lite modellt használja, saját API-kulccsal. A kulcs a beállításokban adható meg, nem kerül a kódba. Minden AI-funkció **elhagyható**: ha nincs net vagy kulcs, az app ugyanúgy működik.

| Hol | Mit csinál | Mikor fut |
|---|---|---|
| Hangrögzítés | hangból strukturált elem | rögzítéskor, ha van net |
| Kategorizálás | besorolja a kategória nélküli elemet, vagy ha bizonytalan, nem sorolja be | rögzítés után, offline esetén később |
| Nagy célok | lépésjavaslat | csak gombnyomásra |
| Heti összegzés | rövid szöveges összefoglaló | a heti összegzéskor |

**Amire szándékosan nem használjuk:** automatikus napi beosztásra és automatikus célfelbontásra.

---

## 6. Technológia

| Terület | Választás |
|---|---|
| Nyelv / UI | Kotlin + Jetpack Compose (Material 3) |
| Helyi adatbázis | Room (SQLite) – minden adat itt van |
| Háttérfeladatok | WorkManager (AI-sor, emlékeztetők, heti összegzés) |
| Widget | Jetpack Glance |
| Gyorsgomb | Quick Settings TileService |
| Beszéd offline | Android SpeechRecognizer (magyar, eszközön) |
| AI | Gemini API REST hívás (Flash-Lite), hangbemenettel |
| Naptár | Android CalendarContract (olvasás + írás a Google-fiók naptárába) |
| Helyszín | Google Play Services Geofencing |
| Képmegosztás | Compose nézet → bitmap → Android megosztás menü |
| Terjesztés | Aláírt release APK, kézi telepítés |

**Miért natív Kotlin:** a widget, a gyorsgomb, a beszédfelismerés, a geofence, a naptár és a háttérfeladatok mind első osztályúan támogatottak benne, és csak Androidra kell.

---

## 7. Adatmodell (fő entitások)

- **Category**: név, szín, ikon
- **Item**:
  - típus (teendő / ötlet);
  - cím, jegyzet, kategória;
  - prioritás (1–5);
  - határidő, konkrét időpont, naptáresemény-azonosító;
  - helyszín;
  - becsült időtartam;
  - halasztásszámláló;
  - állapot, létrehozás és teljesítés ideje;
  - célhoz vagy mérföldkőhöz kapcsolás;
  - AI-feldolgozás állapota.
- **Habit**: cím, kategória, gyakoriság, időmérés van-e
- **HabitLog**: teljesítés dátuma, mért idő
- **Goal** / **Milestone**: cím, céldátum, állapot, teljesítés ideje
- **TimeSession**: kapcsolt elem, kezdés, befejezés
- **Achievement**: típus (cél, rekord), dátum, leírás
- **Settings**: csendes órák, heti összegzés időpontja, API-kulcs

---

## 8. Nincs benne az MVP-ben

- Közös vagy megosztott listák, más felhasználók
- Felhőszinkron és felhős biztonsági mentés (minden csak az eszközön van)
- NFC-indítók (később)
- iOS és web
- Automatikus AI-alapú napi tervezés
