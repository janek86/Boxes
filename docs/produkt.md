# Boxes: katalog rzeczy w domu

## Kontekst

Domownicy chowają rzeczy w pudełkach, kartonach i szafkach, a potem nie mogą ich znaleźć, sprzedać ani oddać. Aplikacja ma szybko odpowiadać na pytanie „gdzie to jest?”. Dodawanie i przenoszenie musi być na tyle proste, żeby rodzina naprawdę z niej korzystała.

**Twoje decyzje:**
- natywnie: Kotlin na Androida, Swift na iPhone'a
- bez internetu tylko przeglądanie i szukanie
- najpierw testy w rodzinie, potem sklepy

**Stan wyjściowy:** repo `/home/dev29/Android/Boxes` zawiera tylko README i licencję MIT. Są JDK 17, Docker, Node i Android SDK 35/36. Nie ma Maca, iPhone'a ani konta Apple Developer.

**Wniosek:** zaczynamy od Androida. iPhone pozostaje celem, ale jego etap rusza dopiero, gdy będzie Mac. Wspólne reguły (uprawnienia, przenoszenie, limity) trzymamy na serwerze, żeby nie pisać ich dwa razy.

## 1. Funkcjonalności

### MVP dla rodziny
- **Miejsca jako drzewo:** dom → pokój → szafa → karton → mniejsze pudełko. Każde ma nazwę, zdjęcie i kod QR.
- **Szybkie dodawanie:** zdjęcie → nazwa → zapisz. Opcjonalnie ilość, opis i tagi. „Zapisz i dodaj następną” zostaje w tym samym pudełku.
- **Rodzaje rzeczy:** zwykła rzecz, książka, ubranie. Książkę dodaje się skanem kodu kreskowego (ISBN): tytuł, autor, wydawca i rok przychodzą z Biblioteki Narodowej, Open Library lub Google Books. Ubranie ma tagi do zaznaczenia: dla kogo, rozmiar, stan, pora roku. Każda rzecz może mieć też własne tagi, z podpowiedziami tych już używanych w domu.
- **Przenoszenie:** jedna rzecz, wiele zaznaczonych albo całe pudełko z zawartością. Cel wybiera się z listy lub skanując QR.
- **Szukanie** po nazwie, opisie i tagach, bez wrażliwości na polskie znaki. Wynik pokazuje pełną ścieżkę, np. „Piwnica › Regał › Karton 7”.
- **Status:** zostaje, do sprzedania (z ceną), do oddania, pożyczone (komu), sprzedane, oddane, wyrzucone. Osobna lista „Do sprzedania / oddania”.
- **Etykiety QR:** arkusz A4 w PDF. Skan otwiera zawartość pudełka.
- **Rodzina:** wspólny dom, zaproszenie kodem, role właściciel i domownik.
- **Historia:** kto i kiedy dodał, przeniósł lub zmienił rzecz.
- **Offline:** przeglądanie, szukanie i skanowanie działają na zapisanej kopii. Zmiany są zablokowane z jasnym komunikatem, a wypełniony formularz nie ginie.

### Później
- rozpoznawanie rzeczy ze zdjęcia (AI): propozycja nazwy i tagów, także kilku rzeczy z jednego zdjęcia
- gotowy opis ogłoszenia i udostępnienie zdjęć do OLX, Vinted lub Allegro przez systemowe „Udostępnij”
- link tylko do odczytu z listą „do oddania” dla znajomych
- przypomnienia: zwrot pożyczonej rzeczy, koniec gwarancji, termin ważności
- paragony, wartość rzeczy i raport PDF dla ubezpieczyciela
- kod kreskowy innych produktów (np. gry, płyty), dodawanie głosem, eksport CSV, tryb przeprowadzki, rzeczy prywatne

### Świadomie pomijamy
Własny marketplace, czat i płatności między użytkownikami.

## 2. Subskrypcja

Płaci **jedna osoba za cały dom**. Podstawowe dzielenie się jest darmowe, bo to domownicy napełniają katalog i polecają aplikację.

| | Darmowa | Premium dla domu |
|---|---|---|
| Rzeczy | do 150 | bez limitu |
| Domownicy | do 3 | do 10 |
| Domy | 1 | kilka (np. działka, magazyn) |
| Zdjęcia na rzecz | 1 | do 10 |
| Szukanie, QR, statusy | tak | tak |
| AI i opisy ogłoszeń | kilka prób | miesięczny limit |
| Paragony, raport PDF, przypomnienia | nie | tak |

- **Cena na start (hipoteza do sprawdzenia):** 14,99 zł/mies. lub 99 zł/rok, z 14 dniami próby.
- **Konkurencja:** [Homvi](https://apps.apple.com/app/id6798872394) 4,99 USD/mies., [QuantumShelf](https://apps.apple.com/us/app/quantumshelf/id6756856769) 7,99 USD/mies. za plan rodzinny, [Stowfolio](https://www.capterra.com/p/10044735/Stowfolio/) ma darmowe pudełka z QR bez limitu i Pro+ za 7,99 USD/mies. Sam QR nie może więc być płatny.
- **Po wygaśnięciu Premium** nic nie znika: dane można czytać, przenosić i eksportować, blokuje się tylko dodawanie ponad limit.
- Limity sprawdza serwer, nie telefon. W testach rodzinnych są wyłączone.

## 3. Technologia

| Część | Wybór |
|---|---|
| Android | Kotlin, Jetpack Compose, Material 3, min. Android 8 (API 26) |
| Android: dane | Room (kopia offline), supabase-kt, Coil (zdjęcia) |
| Android: aparat i QR | CameraX, ML Kit Barcode; generowanie QR przez ZXing |
| iPhone | Swift, SwiftUI, GRDB, supabase-swift, VisionKit |
| Serwer | Supabase w regionie UE: Postgres, logowanie, zdjęcia, Edge Functions |
| Płatności | RevenueCat (wspólna obsługa App Store i Google Play) |
| CI | GitHub Actions |

**Układ repo:** `android/`, `ios/` (później), `supabase/` (migracje i testy), `docs/`.

**Model danych:**
- `households`, `household_members`, `invites`
- `places`: drzewo przez `parent_id`, rodzaj, unikalny `qr_code`
- `items`: `place_id`, nazwa, ilość, status, cena, komu pożyczone, rodzaj (`category`), autor, kod kreskowy, tagi (lista tekstów w `tags`)
- `item_photos`, `activity_log`

**Najważniejsze zasady:**
- Każda tabela ma `household_id` i reguły RLS: dom widzą tylko jego członkowie. To samo dotyczy zdjęć w prywatnym magazynie.
- Przenoszenie i zaproszenia to funkcje w bazie (`move_items`, `move_place`, `create_invite`, `accept_invite`). `move_place` nie pozwala włożyć pudełka do niego samego, a wpis do historii powstaje w tej samej transakcji.
- Usuwanie jest miękkie (`deleted_at`). Telefon pobiera zmiany po `updated_at` i zapisuje w Room, a ekrany czytają tylko z Room.
- Zdjęcia są zmniejszane w telefonie przed wysłaniem. Miniatury trafiają do pamięci offline.
- QR zawiera adres `https://boxes.atsorin.com/b/<losowy-kod>` (pole `BOX_LINK_HOST` w `android/app/build.gradle.kts`). To **domena robocza** na czas projektowania. Jeśli docelowa będzie inna, etykiety wydrukowane z roboczą trzeba nakleić ponownie, dlatego przed testem w domu (etap 4) decydujemy, czy zostaje. Skaner w aplikacji rozpoznaje też sam kod bez adresu.
- Subdomena nie jest jeszcze ustawiona. Do etapu 3 potrzebne są: rekord DNS, HTTPS, plik `https://boxes.atsorin.com/.well-known/assetlinks.json` z odciskiem SHA-256 klucza podpisującego aplikację (debug i wydanie), żeby Android otwierał link od razu w aplikacji, oraz prosta strona pod `/b/*` dla telefonów bez aplikacji. Wystarczy darmowy hosting statyczny, np. GitHub Pages lub Cloudflare Pages. Do tego czasu skan etykiety działa tylko w skanerze aplikacji.
- Logowanie w testach: e-mail i hasło. Przed publikacją dochodzą Google, Apple i reset hasła mailem.

## 4. Plan pracy

Szacunki są orientacyjne, dla jednej osoby po godzinach z moją pomocą.

| Etap | Zakres | Czas |
|---|---|---|
| 0. Fundament | Projekt Android, lokalny Supabase, CI, szkic ekranów | 1 tydz. |
| 1. Rdzeń | Baza z RLS, logowanie, dom, miejsca, rzeczy, zdjęcia | 2–3 tyg. |
| 2. Codzienne użycie | Przenoszenie, statusy, szukanie, kopia offline | 2 tyg. |
| 3. QR i rodzina | Skaner, etykiety PDF, zaproszenia, historia | 1–2 tyg. |
| 4. Test w domu | Serwer w chmurze, APK dla domowników, poprawki | 3–4 tyg. |
| 5. iPhone | Te same funkcje w SwiftUI, TestFlight | 5–7 tyg. |
| 6. Sklepy | Subskrypcja, polityka prywatności, usuwanie konta, publikacja | 3–4 tyg. |
| 7. Rozwój | AI, ogłoszenia, przypomnienia, raporty | na bieżąco |

**Warunek przejścia z etapu 4 do 5:** co najmniej 2 domowników, około 100 rzeczy, dodanie rzeczy w mniej niż 15 sekund i znalezienie w mniej niż 10. Jeśli się nie uda, najpierw poprawiamy obsługę.

### Zakres pierwszej gałęzi (etapy 0 i 1)
Tylko etapy 0 i 1, na osobnej gałęzi:
1. `supabase/migrations/`: tabele, RLS, funkcje, prywatny magazyn zdjęć; `supabase/tests/`: testy uprawnień.
2. `android/`: projekt Gradle z pakietami `data/` (Room, Supabase, repozytoria), `domain/` i `ui/` (logowanie, dom, miejsca, rzecz, dodawanie).
3. `.github/workflows/`: budowanie i testy Androida oraz testy bazy.
4. `README.md`: uruchomienie lokalne; `docs/`: ten opis produktu.

Interfejs po polsku, teksty od razu w zasobach, żeby łatwo dodać angielski. Roboczy identyfikator aplikacji: `io.github.janek86.boxes` (po publikacji nie da się go zmienić).

## 5. Ryzyka i rzeczy po Twojej stronie

- **iPhone:** do etapu 5 potrzebne są Mac, iPhone i konto Apple Developer (ok. 99 USD/rok). macOS w CI skompiluje kod, ale nie zastąpi wygodnej pracy i testów aparatu.
- **Dwa kody:** każda nowa funkcja ekranowa powstaje dwa razy. Dlatego iPhone rusza dopiero po ustabilizowaniu Androida.
- **Telefon z Androidem** będzie potrzebny do realnych testów aparatu i QR. Emulator wystarczy na początek.
- **Google Play:** konto kosztuje ok. 25 USD jednorazowo, a nowe konta prywatne muszą przejść test zamknięty z grupą testerów. Aktualne wymagania sprawdzimy przed etapem 6.
- **Supabase:** testy powinny zmieścić się w darmowym planie; płatny to [ok. 25 USD/mies.](https://supabase.com/pricing.md) Limity potwierdzimy przed etapem 4.
- **Licencja MIT** pozwala każdemu, kto ma kod, użyć go komercyjnie. Przed publikacją zdecyduj, czy ją zostawić.

## 6. Weryfikacja etapów 0 i 1

- **Baza:** `npx supabase start`, potem `npx supabase test db`. Testy potwierdzają, że obca osoba nie odczyta ani nie zmieni danych i zdjęć innego domu oraz że drzewo miejsc nie może się zapętlić.
- **Android:** `./gradlew lint testDebugUnitTest assembleDebug`, a na emulatorze API 35 `connectedDebugAndroidTest`.
- **Ręcznie na emulatorze:** rejestracja → dom → piwnica → karton → rzecz ze zdjęciem → ponowne uruchomienie → dane nadal są. Drugie konto nie widzi tego domu.
- **Etapy 2–3:** tryb samolotowy (szukanie działa, edycja zablokowana), przeniesienie kartonu z zawartością, skan wydrukowanej etykiety, zmiana widoczna na drugim telefonie.
