# Teendők – személyes Android app

Natív Android to-do app (teendők, szokások, nagy célok), hang az első rögzítési mód, offline az első.
Spec: `SPEC.md`. Építési terv, fázisok, döntések: `PLAN.md`. Mindig az aktuális fázison dolgozz, ne előre.

## Stack
- Kotlin + Jetpack Compose (Material 3, dinamikus színek), AGP 9 (beépített Kotlin)
- Room, DataStore, WorkManager, AlarmManager (pontos emlékeztetők), Glance (widget), TileService
- Gemini REST (Flash-Lite), csak opcionálisan; nélküle minden működik
- minSdk 31, compileSdk 37.2, targetSdk 36
- CI: GitHub Actions → aláírt release APK → GitHub Pages letöltőoldal (`site/`), csak `main`-ről

## Szabályok
- Minimális kód. Nincs spekulatív absztrakció, nincs „később jól jön” kód, nincs DI-keretrendszer.
- Entitás, függőség, engedély csak abban a fázisban kerül be, amelyik használja.
- UI szöveg magyarul, tegezve, röviden; kód (változók, táblák, fájlok) angolul.
- Minden adat Roomban; adatbázis-változás csak Room migrációval (exportált séma).
- Ami netet kér (AI), az WorkManager-sorba kerül; a felület soha nem vár rá.
- Ha valami nem egyértelmű, kérdezz, ne találgass.

## Ellenőrzés (minden lépés után)
1. `./gradlew testDebugUnitTest assembleRelease`
2. Üzleti logika (prioritás, értelmező, streak, időzítés) unit tesztelve.
3. UI változásnál: a Robolectric képernyőképeket (`app/build/screenshots/`, világos + sötét, 390 dp) nézd meg.
4. Fázis végén a `PLAN.md` „Kész, ha” feltételét ténylegesen ellenőrizd.
