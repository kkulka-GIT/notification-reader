# Czytnik 2.1

Czytnik zapisuje powiadomienia na telefonie i czyta je po polsku. Po instalacji domyślnie milczy, dopóki nie wybierzesz konkretnej słuchawki Bluetooth. Aplikacja nie wymaga internetu. Do pracy offline wybierz lokalny polski głos w systemowym silniku syntezy.

## Jak zacząć

1. **W starszych wersjach Czytnika wyłącz automatyczny odczyt.** Zachowaj starszą aplikację, jeśli chcesz mieć dostęp do jej historii. Wariant instalacyjny `standalone` działa obok niej i zaczyna z osobną historią i ustawieniami.
2. Sparuj słuchawkę w Androidzie. Włącz dla niej dźwięk multimediów. Otwórz **Czytnik 2.1 → Opcje → Wybierz słuchawkę**. Zezwól na dostęp do urządzeń w pobliżu i wskaż urządzenie na liście. Czytnik nie skanuje otoczenia.
3. Uruchom **Próbę głosu**. W zakładce **Historia** wybierz **Nadaj dostęp** i zezwól aplikacji **Czytnik 2.1** na dostęp do powiadomień. Dostęp obejmuje prywatną treść.
4. W **Opcjach** możesz dodać kafelek **Wycisz czytnik**. Jeśli go nie widzisz, dodaj go w edycji szybkich ustawień Androida. Aktywny kafelek oznacza wyciszenie. Ponowne dotknięcie przywraca poprzednie zasady. Przy zablokowanym telefonie wznowienie wymaga odblokowania.

## Gdzie czytać

- **Wybrana słuchawka** sprawdza konkretne sparowane urządzenie. Identyczna nazwa drugiej słuchawki nie daje jej dostępu.
- **Dowolne słuchawki Bluetooth** dopuszcza rozpoznane słuchawki i aparaty słuchowe. Jeśli telefon nie rozpoznaje typu zestawu, wybierz go imiennie. Dla ochrony prywatności lepiej wybrać konkretną słuchawkę.
- **Zawsze, także przez głośnik** pozwala czytać przez wyjście wybrane przez system. Włączenie wymaga potwierdzenia.

**Bez słuchawki** domyślnie obowiązuje cisza. Dźwięki powiadomień innych aplikacji działają jak dotychczas. Jeśli sam włączysz zapowiedź na głośniku telefonu, usłyszysz „Nowa wiadomość” albo nazwę aplikacji. Ręczne odczyty i próby głosu także wymagają właściwego wyjścia. Po rozłączeniu Czytnik przerywa mowę i usuwa kolejkę odczytu. Historia pozostaje. Po połączeniu automatycznie czytane są tylko nowe powiadomienia.

**Wstrzymaj na czas rozmowy** domyślnie zatrzymuje odczyt, gdy Android sygnalizuje połączenie, nagrywanie lub odtwarzanie mowy. Czytnik sprawdza stan systemu, bez dostępu do mikrofonu. W czasie pauzy nowe powiadomienia trafiają do historii. Sygnały zależą od aplikacji głosowej i telefonu. Jeśli rozmowa pozostaje niewykryta, użyj kafelka. Kafelek nie zmienia głośności TalkBacka ani innych aplikacji.

### Ograniczenia ochrony

Rozpoznanie adresu urządzenia wymaga Androida 9 lub nowszego i dostępu do sparowanych urządzeń. Brak wiarygodnego identyfikatora blokuje prywatny odczyt. Czytnik sprawdza wyjście przed syntezą i na aktywnym odtwarzaczu, najpierw podając ciszę. Android 16 umożliwia kontrolę listy wyjść odtwarzacza. W starszych wersjach Android udostępnia mniej danych o równoczesnych wyjściach. Zmiana trasy i powiadomienie aplikacji są asynchroniczne. Przy nagłym rozłączeniu na konkretnym telefonie może być słyszalny krótki fragment już buforowanego dźwięku. Pierwszą próbę wykonaj z neutralnym tekstem.

## Historia i opcje

- **Szukaj** przeszukuje nazwę aplikacji, tytuł, treść, rozszerzenie i podtekst. Możesz połączyć nazwę nadawcy z fragmentem wiadomości, np. „Łukasz pociąg”. Wielkość liter nie ma znaczenia.
- **Ważne** w szczegółach oznacza wpis. Przycisk Ważne na liście włącza lub wyłącza filtr. Można go łączyć z wyszukiwaniem. Oznaczenie nie chroni przed usunięciem ani przed limitem tysiąca ostatnich wpisów.
- **Godziny ciszy** w Opcjach działają codziennie według czasu telefonu, również przez północ. Ustaw początek i koniec, a następnie włącz przełącznik. Na przykład od 22.00 do 7.00 nowe zdarzenia są zapisywane bez odczytu. Wznowienie nie odtwarza zaległych powiadomień.
- **Tempo mowy** w Opcjach pozwala wybrać od 75 do 200 procent. Wybór uruchamia próbkę i dotyczy zarówno automatycznego, jak i ręcznego odczytu. Tempo TalkBack pozostaje niezależne.

## Sterowanie i prywatność

Przycisk **Wstrzymaj odczyt** na karcie stanu daje przerwę od kwadransa do dwóch godzin. Zakończenie ręcznej pauzy nadal respektuje godziny ciszy. Zmiana filtrów przerywa bieżący odczyt automatyczny.

W zakładce **Aplikacje** otwórz źródło, żeby je wyciszyć lub przywrócić. Wyciszenie zostaje po usunięciu historii. Tryb wiadomości i e-maili wykorzystuje kategorię Androida, dane wiadomości i rozpoznawane aplikacje. Jeśli nadawca wysyła wyłącznie powiadomienia zbiorcze, wyłącz pomijanie podsumowań grup.

Filtry dotyczą automatycznego głosu. Lokalna historia i ręczny odczyt mogą zawierać pełny tekst. Czytnik może mówić przy zablokowanym ekranie. Aby całkowicie zatrzymać odbiór, odbierz dostęp w Androidzie. Historię usuwa się osobno w Opcjach. W wersji 2.0 wyłączono zapisywanie i kopiowanie logów diagnostycznych oraz usunięto pola techniczne z ekranu szczegółów.

## Interfejs

Jasna i ciemna paleta zmieniają się wraz z ustawieniem systemu. Na wąskim ekranie lub przy dużej czcionce przyciski wyszukiwania i odczytu układają się pionowo. Historia wczytuje po trzydzieści wpisów. Przycisk „Pokaż starsze” rozszerza listę.

## Budowanie

Wymagane są JDK 17, Gradle 8.11.1, Android SDK 36 i Build Tools 35.0.0. Minimalna wersja Androida to 8.0. Wersja docelowa pozostaje na poziomie API 34. Ustaw ANDROID_HOME lub sdk.dir w local.properties. Repozytorium nie zawiera wrappera.

```sh
gradle testDebugUnitTest lintDebug assembleStandalone
```

Wariant testowy `standalone` tworzy `app/build/outputs/apk/standalone/app-standalone.apk` z pakietem `com.example.notificationreader.v21`. Do aktualizacji wcześniejszej wersji w miejscu służy `assemblePreview` z identyfikatorem `com.example.notificationreader.v2`. Oba warianty korzystają z lokalnego podpisu testowego. Aktualizacja w miejscu wymaga tego samego klucza co poprzednia instalacja. Kluczy podpisujących nie umieszczaj w repozytorium.

Na Debianie ARM w Termux/proot, jeśli używasz lokalnego aapt2, dopisz do ~/.gradle/gradle.properties poniższy wiersz po sprawdzeniu ścieżki.

```properties
android.aapt2FromMavenOverride=/usr/lib/android-sdk/build-tools/debian/aapt2
```

## Próba na telefonie

- Zostaw włączony tylko nowy Czytnik. Bez wybranej słuchawki sprawdź ciszę przy nowym powiadomieniu, odczycie historii i próbie głosu.
- Wybierz słuchawkę. Sprawdź odczyt próbny, odczyt historii i dłuższą wiadomość testową. Odłącz słuchawkę w połowie zdania. Sprawdź, czy telefon milczy i czy ponowne połączenie nie odtwarza kolejki.
- Pozostaw słuchawkę połączoną, ale przełącz multimedia na głośnik. Sprawdź osobno ciszę, zapowiedź ogólną i nazwę aplikacji. Powtórz z drugim urządzeniem Bluetooth i po cofnięciu uprawnienia.
- Uruchom rozmowę głosową, sprawdź oba kierunki mowy, przerwę w rozmowie i jej zakończenie. Oddzielnie sprawdź funkcję czytania na głos. Przetestuj kafelek w czasie odczytu i aktywnej pauzy.

- Z TalkBack, powiększoną czcionką i w obu motywach przejdź przez trzy sekcje. Sprawdź nagłówki, stan przełączników i przycisk odświeżania.
- Oznacz wiadomość jako ważną, obróć ekran i wróć. Po ponownym uruchomieniu wyszukaj fragment tekstu z filtrem Ważne.
- Ustaw ciszę na najbliższe dwie minuty i wyślij powiadomienia przed, w trakcie i po zakończeniu. Sprawdź historię i odczyt.
- Porównaj próbkę głosu z ręcznym odczytem i nową wiadomością. W trybie samej nazwy sprawdź, czy przy automatycznym odczycie nie słychać nadawcy ani tekstu.
