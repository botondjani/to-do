# Teendők – személyes Android app

Natív Android to-do app (teendők, szokások, nagy célok), hang az első rögzítési mód, offline az első.
Spec: `SPEC.md`. Építési terv, fázisok, döntések: `PLAN.md`. Mindig az aktuális fázison dolgozz, ne előre.

## Stack
- Kotlin + Jetpack Compose (Material 3, saját színséma), AGP 9 (beépített Kotlin)
- Room, DataStore, WorkManager, AlarmManager (pontos emlékeztetők), Glance (widget), TileService
- Gemini REST (Flash-Lite), csak opcionálisan; nélküle minden működik
- minSdk 31, compileSdk 37.2, targetSdk 36 — Android 12-n is működnie kell (nincs POST_NOTIFICATIONS, USE_EXACT_ALARM)
- CI: GitHub Actions → aláírt release APK → GitHub Pages letöltőoldal (`site/`), csak `main`-ről

## Szabályok
- Minimális kód. Nincs spekulatív absztrakció, nincs „később jól jön” kód, nincs DI-keretrendszer.
- Entitás, függőség, engedély csak abban a fázisban kerül be, amelyik használja.
- UI szöveg magyarul, tegezve, röviden; kód (változók, táblák, fájlok) angolul.
- Minden adat Roomban; adatbázis-változás csak Room migrációval (exportált séma).
- Ami netet kér (AI), az WorkManager-sorba kerül; a felület soha nem vár rá.
- Ha valami nem egyértelmű, kérdezz, ne találgass.

## Dizájn
- Tinta + papír + egy erős narancs kiemelőszín (`ui/Theme.kt`). Narancs kitöltésen tinta szöveg (fehér nem éri el az AA-t); narancs szöveg világosban a sötétebb `primary`.
- Betűk: Bricolage Grotesque (címek, `titleLarge` és felette), Manrope (minden más). OFL licenc: `licenses/`.
- Listasor = `Tile` (kompakt, min. 48 dp, keret és árnyék nélkül; háttér a prioritás szerint, bal szélen kategóriacsík) + jobb oldalt `CheckCircle`. Prioritás `PriorityBadge`, a P3 (alapérték) nem látszik.
- Jobb lent mindig három egyforma `AppFab` (64 dp, narancs): fotó, hang, + — minden képernyőn a Beállítások kivételével; amit felvesznek, a képernyőtől függ.

## Ellenőrzés (minden lépés után)
1. `./gradlew lintDebug testDebugUnitTest assembleRelease` (Lint: 0 hiba)
2. Üzleti logika (prioritás, értelmező, streak, időzítés) unit tesztelve.
3. UI változásnál: a Robolectric képernyőképeket (`app/build/screenshots/`, világos + sötét, 390 dp) nézd meg.
4. Fázis végén a `PLAN.md` „Kész, ha” feltételét ténylegesen ellenőrizd.
