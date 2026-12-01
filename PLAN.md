# Építési terv

Minden fázis végén: zöld CI, aláírt APK a Pages oldalon, és a „Kész, ha” ténylegesen kipróbálva a telefonon.

| # | Fázis | Tartalom | Kész, ha | Állapot |
|---|---|---|---|---|
| 0 | Alap | Projekt, Compose M3 téma, üres Ma nézet, CI → aláírt APK → Pages | Az APK települ a Pages oldalról, megjelenik az üres Ma nézet | kész (aláírt APK a Pages oldalon) |
| 1 | Teendők | Room (Category, Item), teendők és ötletek létrehozása/szerkesztése, kategóriák, Beérkezett, Összes (szűrés), Ötletek, szöveges bevitel, megjelenített prioritás, kész-animáció | Prioritásszámítás unit tesztelve; 20 teendő felvihető, szerkeszthető | kész – telefonon ellenőrizendő |
| 2 | Hang offline | **Először teszt: magyar offline beszédfelismerés a telefonon.** Beszédfelismerés, szabályalapú értelmező, gyorskártya, lebegő mikrofon, widget, gyorsbeállítás-csempe | Zárolt képernyőről 2 mozdulat a mentésig; az értelmező ≥ 90% egy 50 mondatos magyar tesztkészleten | értelmező 50/50 ✓; hang, widget, csempe telefonon ellenőrizendő |
| 3 | Értesítések | AlarmManager emlékeztetők, Kész/Később/Holnap, 3. halasztás utáni kérdés, némítás, csendes órák | Újraindítás után is megmaradnak; csendes órákban nem szól | kész, tesztelve (ütemezés, gombok, némítás); telefonon ellenőrizendő |
| 4 | Gemini | API-kulcs (titkosítva), AI-sor, szövegből strukturált elem, automatikus kategorizálás bizonytalansági küszöbbel | Repülő módban rögzített elem net után besorolódik; kulcs nélkül minden működik | kész, tesztelve (prompt, válasz, alkalmazás); éles hívás kulccsal telefonon ellenőrizendő |
| 5 | Naptár + Ma | CalendarContract írás/olvasás, szabad idősávok, „Ma jól megcsinálható” (max. 3) | Offline rögzített időpont is megjelenik a Google Naptárban | kész, javaslat-logika tesztelve; naptárírás telefonon ellenőrizendő |
| 6 | Szokások + időmérő | Habit, HabitLog, gyakoriságok, heti haladás, streak, TimeSession | Streak és heti haladás (pl. 2/3) nap- és hétváltáskor is helyes | kész, tesztelve (streak, heti haladás, időmérő); telefonon ellenőrizendő |
| 7 | Célok | Goal → Milestone → Item, „Javasolj lépéseket” egyenkénti elfogadással, Trófeafal | Teljesített cél dátummal a Trófeafalon | kész, tesztelve (haladás, teljesítés → trófea, törlés); telefonon ellenőrizendő |
| 8 | Heti összegzés | Ütemezett értesítés, végigvezetett review, rekord, AI-összefoglaló, lista megosztása képként | Egy teljes review végigvihető, a kép megosztható | kész, tesztelve (statisztika, rekord, emlékeztető időzítése); megosztás telefonon ellenőrizendő |
| 9 | Helyszín | Mentett helyek (Place), geofence, háttérbeli helyhozzáférés | A „boltnál” emlékeztető megérkezéskor szól | kész, tesztelve (értelmező, helyek); geofence csak telefonon ellenőrizhető |
| 10 | Mentés | Adatbázis-mentés fájlba és visszatöltés | Export → adatok törlése → import után minden adat visszajön | kész, tesztelve (export → módosítás → visszatöltés) |

## Döntések (a spec kiegészítése)
- **Hang:** net + Gemini-kulcs esetén a Gemini kapja a felvételt (16 kHz WAV, szünetnél vagy a „Kész” gombra áll le) és egy lépésben leírja és strukturálja (ahogy a spec eredetileg is írta) — nem függ az Android magyar támogatásától. Különben az Android felismerője (Google-é, ha van): net mellett online, offline csak net nélkül; ha az offline magyar csomag hiányzik, automatikusan online próbálja; utána a szabályalapú értelmező, és a Gemini később rendez, ha tud.
- **Gyorskártya:** azonnali mentés a szabályalapú értelmezéssel; a Gemini eredménye utólag frissíti a mezőket.
- **Emlékeztetők:** AlarmManager (`USE_EXACT_ALARM`); WorkManager csak az AI-sorra és a heti összegzésre.
- **Naptár:** csak app → naptár irány; az esemény emlékeztető nélkül kerül be, csak az app értesít. Választható naptár (alap: elsődleges). Kész teendő eseménye marad, törölté törlődik.
- **Határidő vs. időpont:** „-ig” = határidő („péntekig”, „holnap 5-ig”); óra „-ig” nélkül = konkrét időpont, naptárba megy („holnap 5-kor fogorvos”); csak dátum = határidő. Az emlékeztető az időpontnál szól.
- **Ma jól megcsinálható:** a mai szabad idő (most → csendes éjjel kezdete, alap 22:00, mínusz foglalt naptáresemények); max. 3 teendő, ami még nincs a Ma listán, prioritás szerint, ha belefér a becsült ideje (alap 30 perc); a javaslatok nem fedik egymást.
- **Prioritás (dinamikus):** alapérték 3; a megjelenített = max(saját, határidő-nyomás). Nyomás: határidő előtti nap 3, a napján 4, délután (vagy beállított óra előtt 3 órával) 5, lejárt 5. Saját prioritást soha nem csökkent. (A SPEC eredeti +1/+2 szabályát a felhasználó kérésére cseréltük.)
- **Csak határidős teendő:** a határidő napján reggel 8-kor egy összesítő értesítés. A 8:00-s riasztás minden nap lefut (akkor is, ha nincs mit mondani), így a később felvett mai teendő nem csörög azonnal; ha 8-kor nem tudott szólni (kikapcsolt telefon, csendes óra), délig még pótolja, utána aznap kihagyja.
- **Később** = +1 óra; **Holnap** = holnap 9:00. A halasztás csak az emlékeztetőt viszi odébb, a határidőt nem.
- **3. halasztás után** a következő értesítés gombjai: *Bontsd kisebbre* (megnyitja a szerkesztőt), *Későbbre* (holnap 9:00, számláló nullázva), *Töröld*.
- **Némítás:** 1 órára / ma estig (20:00) / bekapcsolásig. Csendes órák: éjjel (alap: be, 22–7), munkaidő hétköznap (alap: ki, 9–17). Csendben esedékes értesítés a csend végén jön.
- **Ütemezés:** egyetlen pontos riasztás mindig a következő eseményre; minden adat- vagy beállításváltozás újraszámolja.
- **Legjobb hét:** kész teendők + teljesített szokásalkalmak száma.
- **Heti N× szokás:** minden nap látszik a Ma nézetben, amíg a heti cél nincs meg.
- **Időmérő:** egyszerre csak egy fut; új indítása leállítja a futót. A futó mérés az adatbázisban él (appbezárást túléli), a fejléc alatti sávban látszik és állítható le. Teendőnél a szerkesztőből indítható, a mért idő ott látszik.
- **Szokások:** pipálás minden szokásnál; időméréses szokásnál a leállított mérés is teljesítésnek számít (a mért idővel). Sorozat: napi → nap, adott napokon → alkalom (a kihagyott nem ütemezett nap nem töri), heti N× → hét. A mai, még nem teljesített nap/hét nem töri a sorozatot.
- **Ismétlődő teendők:** nincsenek az MVP-ben.
- **Helyszín:** mentett helyek listája („jelenlegi helyem mentése”, 150 m sugár), térképválasztó nélkül. Geofence csak olyan helyre, amihez nyitott teendő tartozik; belépéskor az ottani teendők értesítést kapnak (csendes órában/némításkor nem). Hangból: „ha a boltnál vagy …”, „… a boltban”. Kell hozzá a „Mindig” helyhozzáférés.
- **Új elem a Ma nézetből:** mai határidőt kap, különben nem látszana ott.
- **Lista:** minden elem külön csempe, kerek pipa jobb oldalon (egyértelmű, melyik pipa melyik elemé); prioritás kis jelvény a második sorban (P3 nem látszik, P4–5 narancs).
- **Rögzítés:** jobb alul „+” (szöveges), fölötte ugyanakkora mikrofon; a hangrögzítés külön, zárolt képernyőn is megjelenő ablak.
- **Widgetek:** „Ma” (mai teendők max. 5, kipipálható, alul mikrofon és „+”) és a kicsi mikrofonos; mindkettőnek van előnézete.
- **Beállítások → Állapot:** minden engedély/funkció ✓/✗-vel és javító gombbal; Gemini-kulcs kipróbálható.
- **Navigáció:** oldalsó menü (a 10 nézet nem fér el alsó sávon).
- **Nagy célok:** cél → mérföldkövek → teendők, kézzel. „Javasolj lépéseket” csak gombnyomásra, közvetlen hívás töltésjelzővel (kivétel a sor-szabály alól, mert a felhasználó vár rá); a javaslatok egyenként mérföldkőként vehetők fel. A cél teljesítése a felhasználó döntése, nem automatikus. Cél törlésekor a teendők megmaradnak, leválasztva.
- **Gemini-kulcs:** a beállításokban marad (nem kerül az APK-ba, mert az nyilvános); az azonos aláírás miatt frissítéskor megmarad.
- **Heti összegzés:** emlékeztető a beállított napon és időben (alap: vasárnap 18:00) ugyanazzal az egy riasztással; telepítés előtti alkalom nem szól, kihagyott (kikapcsolt telefon) igen. A review a legutóbbi összegzőnap hetéről szól. Lépések: elvégezve, szokások, mért idő kategóriánként, Beérkezett kiürítése, jövő hét fókusza (a Ma nézet tetején látszik), opcionális Gemini-összefoglaló gombra, lezárás. „Legjobb hét” = pipák száma (kész teendő + szokásteljesítés); új csúcs lezáráskor a Trófeafalra kerül.
- **Megosztás:** Ma, Összes (szűrt kategória) és Heti összegzés képként, előnézettel, Android megosztás menün át.
- **Mentés:** JSON helyett az egész adatbázis egy fájlba (SQLite `VACUUM INTO`): kevesebb kód, pontos másolat, régebbi mentést a Room-migráció frissít. Visszatöltéskor ellenőrzi, hogy Teendők-mentés-e és nem újabb verzióból jön; utána az app újraindul. A Gemini-kulcs nincs benne (a telefon kulcsával titkosított).
- **Reggeli lista („Ne hagyd otthon”, opcionális):** minden napos és csak egy reggelre szóló tételek; este a holnap reggelit állítod. A kezdéstől (alap 6:00) minden kipipálatlan tétel el nem húzható értesítés „Megvan” gombbal, amíg ki nem pipálod; a csendes órák és a némítás nem tiltják. Hang nélküli (ne ébresszen), de narancs fénnyel villog, ahol a telefon tudja. A Ma nézet tetején pulzáló kártya, a widget tetején narancs blokk, mindkettő pipálható. Üres lista = semmi.
- **Tudás mező** (Beállítások): nevek, helyek, szavak; a Gemini megkapja, a nagybetűs szavakból (nem mondatkezdő töltelékszavakból) névlista lesz: offline is helyesen írja őket toldalékkal („panninak” → „Panninak”), Android 13+ felismerőnek „biasing”. Csupa nagybetűs cím → normál írásmód.
- **Színkód:** a csempe háttere a (megjelenített) prioritás szerint: P5 erősen, P4 halványan narancs; a kategória színe csak a bal oldali sáv.
- **Emlékeztető időzítése:** határidő órával → 1 órával előtte („Hamarosan lejár”), időpont → 15 perccel előtte; ha már késő, akkor a pillanatában.
- **Esti emlékeztető** (alap 22:00, állítható): a mára esedékes (és lejárt) nyitott teendők egy értesítésben; a csendes órák nem tiltják, a némítás igen.
- **Több dolog egy mondatban (Gemini hang):** a felvételből több elem lehet: teendő, ötlet, vagy reggeli lista tétel adott reggelre („holnap el kell vinni”); kért emlékeztető (remind_at) felülírja az alap előjelzést.
- **Widgetek:** Ma (nagy, görgethető: reggeli lista, mai teendők színsávval, szokások, mind pipálható, mikrofon és „+” felül), Következő (3×1: legfontosabb mai teendő + mikrofon), Mikrofon (1×1). A korábbi „nem tölt be / gombok nem mennek / nem frissül” oka: R8 full mode kiszedte a reflexióval hívott konstruktorokat (Glance ActionCallback, WorkManager InputMerger) és átnevezte a widget-osztályokat → `proguard-rules.pro`.
- **Ma kész:** a ma befejezett teendők a Ma nézet és a nagy widget alján látszanak, onnan visszanyithatók.
- **Gemini hangfelvétel:** a beszédküszöb a háttérzajhoz igazodik (első 300 ms), MIC forrás (erősítéssel); a felvétel mindig a Geminihez megy, csak teljesen néma mikrofonnál áll meg.
- **Navigáció:** alsó sáv (Ma, Összes, Szokások, Célok); jobb felső ☰ → jobbról becsúszó, csoportosított menü (Napi / Hosszabb távon / Visszanézés / Beállítás). A menüből nyitott képernyőkön bal felül vissza-nyíl (az utolsó alsó fülre). A menü csak gombbal nyílik (jobb széli húzás ütközne a sor-törléssel).
- **Ma nézet még:** 22:00 (esti idő) után a holnap reggeli lista; a ma felírt, dátum és kategória nélküli teendők külön részben.
- **Ma nézet, ha mára nincs több:** „Holnap” rész a holnapi határidős/időpontos teendőkkel, holnap reggeli sürgősség szerint. A mára elvégzettek egysoros, áthúzott sorok.
- **Törlés:** sort balra húzva, „Visszavonás” snackbarral (Ma, listák); a szerkesztőben is.
- **Hangos beállítások:** némítás, éjszakai/munkaidő csend, esti emlékeztető, heti összegzés (most már ki is kapcsolható), reggeli lista ideje; „jegyezd meg…” → Tudás. Minden visszavonható a gyorskártyán.
- **Dokumentumok a Tudásban:** szöveges fájl vagy PDF (a PDF-et a Gemini egyszer, importkor olvassa ki). Hangnál csak a leirathoz illő max. 3 bekezdés (~3000 karakter) megy a promptba (első-5-betű tövek, ritka szavak súlyozva), plusz a dokumentumcímek. Ha nincs leirat (régi út), csak a címek.
- **Hangparancsok meglévőkre:** a modell a lista id-ja mellé a címet is visszaadja (`target_title`); ha az id nem stimmel, cím alapján keresünk (első-5-betű tövek, ≥ 50%). Példák a promptban (átsorolás, prioritás, határidő, törlés), és tiltás, hogy „X törlése” új teendő legyen. A hangértelmezés Flash-Lite-tal megy: a Flash „gondolkodása” ~10 mp-re lassította (kipróbálva, visszavonva). A „Kipróbálás” méri az értelmezés és a beszédmodell idejét.
- **Szokás:** hanggal („legyen szokás, heti háromszor”) vagy a szerkesztőben „Legyen szokás”: a teendőből szokás lesz, a teendő törlődik (visszavonható).
- **Widget:** a pipa mindenhol jobb oldalt, 48 dp-s érintési felület.
- **„Emlékeztess … 18-kor, hogy …”:** időzített teendő (határidő + óra, nem naptári esemény), emlékeztető pontosan akkor; hanggal és offline értelmezővel is. Javítva: az előzetes figyelmeztetés (−1 óra / −15 perc) után az időpontbeli emlékeztető is megszólal (eddig a első után törlődött).
- **Sorrend:** a mai (és lejárt) teendők mindig a holnapiak és a többi előtt, prioritástól függetlenül; a holnapi reggeli lista a mai teendők alatt.
- **Kipipálás:** nincs üzenet (se teendőnél, se szokásnál); a „Ma kész” sorból vissza lehet nyitni.
- **Napszak:** „holnap 6” = 18:00; 1–7 óra délután/este, ha nem hangzik el reggel/hajnal; 8–11 a teendőből (Gemini-prompt). A dokumentumok nagybetűs nevei is a beszédmodell szólistájába kerülnek.
- **Hangfeldolgozás a háttérben:** a felvétel után a Gemini-hívás és a mentés az app szintjén (`Voice`, app.scope) fut, a rögzítő képernyő bezárása nem szakítja meg. Ha a képernyő már nincs nyitva, az eredmény értesítésben jön („Mentve: …”, „Visszavonás” gomb).
- **Ma oldal alján „Többi teendő”:** minden nyitott teendő, ami fent nem látszik (nem mai, nem javaslat, nem a „Holnap” részben), így a hanggal felvett is mindig megtalálható.
- **Gyorsítás:** a modell-lista lekérése csak akkor, ha egyik ismert Flash-Lite azonosító sem működik (eddig minden indításkor egy plusz kérés volt).
- **„Ma jól megcsinálható” törölve** (felhasználói kérés): a javaslat-logika és a naptár-foglaltság lekérés is.
- **Hang eredménye értesítésben:** magas fontosságú csatorna (felülről beúszik); koppintásra egyetlen mentett/módosított teendőnél azt nyitja meg.
- **Mikrofon a zárolt képernyőn:** bekapcsolható; csak zárolva látszik (képernyő ki → megjelenik; bekapcsoláskor csak ha tényleg zárolva van, pl. Smart Lock/zárolási késleltetés alatt nem; feloldás → eltűnik), az app ikonjával, magas fontosságú, néma csatornán, hogy legfelül legyen. A képernyő-eseményeket csak futó app hallja: ha az Android leállítja, a következő indításkor jön vissza. A Gyorsbeállítások csempe is megy zárolva. A rögzítő képernyő zárolva is megjelenik, de szerkeszteni csak feloldás után lehet. (Igazi zárolt-képernyő parancsikont harmadik fél appja nem tud.)
- **Határidő ≠ időpont:** külön kezeljük, egy teendőnek lehet mindkettő (értelmező, Gemini, hangos módosítás); az egyik beállítása nem törli a másikat. „Emlékeztess 18-kor…” = időpont + emlékeztető pontosan akkor.
- **Kompakt sorok:** `Tile` keret nélkül, min. 48 dp, kisebb pipa (26/48 dp); minden hozzáadás/hang gomb `AppFab` 64 dp.
- **Widget:** ha mára nincs több teendő, a holnap reggeli „ne hagyd otthon” lista is látszik (nagy widgeten blokkban, a keskenyen egy sorban).
- **Hangfelismerés:** előbb a `gemini-3.5-transcribe` beszédmodell (Interactions API, hu-HU, szó szerinti mód, névlista: tudás-nevek, kategóriák, helyek), utána a szöveget a Flash-Lite értelmezi. Ha a beszédmodell nem érhető el a kulccsal, a Flash-Lite hallgatja meg a felvételt (régi út). A „Kipróbálás” mindkettőt ellenőrzi.
- **Hangos segítő (csak Gemini-vel):** a promptban a nyitott teendők és ötletek (max. 80, legújabb elöl), a szokások és a reggeli lista, id-vel. Tud: új elem, módosítás (csak a kimondott mezők), kipipálás, törlés, szokás pipálás, reggeli lista elem törlése, és kérdésre rövid választ. Minden azonnal megtörténik; a gyorskártya elhúzása visszavonja. Offline szabályokkal nincs.
- **Szerkesztő:** alsó lap a képernyő kb. 60%-án, egysoros mezők (címke balra), a gombok fixen alul.
- **Hangfelvétel vége:** a csend a saját beszédszinthez és a követett zajszinthez mérve (a telefon erősítése felhúzza a háttérzajt); ~1,2 s szünet után magától küld.
- **Modell:** automatikus: a kulccsal lekért modelllistából a legújabb stabil Flash-Lite (a „-latest” alias megszűnt); a beállításokban felülírható. Strukturált válasz `responseJsonSchema`-val; ha egy modell a sémát elutasítja, séma nélküli JSON-kérés. Hibánál a Gemini saját üzenete látszik.
- **Gemini:** a kulcs Android Keystore-ral titkosítva. Hangos rögzítéskor az elem azonnal ment (szabályok), a nyers szöveg Gemini-sorba kerül; kategória nélküli új elem is. A Gemini csak kitölt, nem ír felül: kategóriát csak létezőre és csak ha biztos, hangos elemnél a hiányzó határidőt/időpontot/prioritást. Net nélkül a sor vár (WorkManager), kulcs nélkül nem fut.
