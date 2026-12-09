# Boxes
App to inventory things at home

Katalog rzeczy w domu: co mamy i w którym pudełku to leży. Opis produktu i plan: [docs/produkt.md](docs/produkt.md).

- `android/`: aplikacja (Kotlin, Jetpack Compose)
- `supabase/`: baza, uprawnienia i ich testy

## Uruchomienie lokalne

Potrzebne: Docker, Node, Android SDK i pełne JDK 17 lub nowsze (to z Android Studio wystarczy).

```sh
npx supabase@3.5.0 start      # lokalny serwer
npx supabase@3.5.0 test db    # testy uprawnień
npx supabase@3.5.0 status     # pokazuje m.in. klucz "publishable"
```

Utwórz `android/local.properties` (plik nie trafia do gita):

```properties
sdk.dir=/sciezka/do/Android/Sdk
supabase.url=http://10.0.2.2:54321
supabase.key=<klucz publishable, nigdy secret>
```

`10.0.2.2` to komputer widziany z emulatora.

```sh
cd android
export JAVA_HOME=/opt/android-studio/jbr   # jeśli systemowa Java nie ma kompilatora
./gradlew lintDebug testDebugUnitTest installDebug
./gradlew connectedDebugAndroidTest        # cała ścieżka; wymaga serwera i emulatora z włączonym ekranem
```

Po pobraniu nowych migracji z gita: `npx supabase@3.5.0 migration up` (bez kasowania danych).

Skaner kodów kreskowych korzysta z usług Google Play, więc na emulatorze potrzebny jest obraz „Google Play”.
Bez nich ISBN można wpisać ręcznie.

Test na emulatorze wylogowuje z aplikacji i zostawia konta testowe w lokalnej bazie.
Czyści ją `npx supabase@3.5.0 db reset`.
