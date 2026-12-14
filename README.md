# Czytnik 2

Czytnik powiadomień na Androida od wersji 8.0. Odczytuje komunikaty po polsku za pomocą syntezy mowy telefonu. Aplikacja nie wymaga uprawnienia do internetu. Do pracy offline wybierz lokalny głos w silniku syntezy.

## Jak zacząć

1. Rozpakuj ZIP, uruchom plik APK i otwórz **Czytnik 2**. Wersja testowa 2.0 ma osobny pakiet. Historia i ustawienia poprzedniej wersji zostają w tamtej aplikacji. Jeśli obie mają dostęp i aktywny głos, możesz słyszeć podwójne komunikaty.
2. W zakładce **Opcje** uruchom **Próbę głosu**. Przy braku dźwięku sprawdź polską syntezę mowy i głośność multimediów. Jeśli używasz głośnika w miejscu publicznym, rozważ **Tylko nazwę aplikacji**.
3. Na ekranie **Historia** wybierz **Nadaj dostęp**. W ustawieniach Androida wskaż **Czytnik 2**. Rozpocznie się odbiór nowych powiadomień. Dostęp obejmuje prywatną treść.
4. Po otrzymaniu wiadomości odśwież historię przyciskiem w prawym górnym rogu. Dotknij karty, żeby otworzyć szczegóły. Przycisk Wstecz prowadzi do listy.

## Cztery nowe funkcje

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

Wymagane są JDK 17, Gradle 8.10.2, Android SDK 34 i Build Tools 34.0.0. Ustaw ANDROID_HOME lub sdk.dir w local.properties. Repozytorium nie zawiera wrappera.

```sh
gradle testDebugUnitTest assemblePreview
```

Wariant preview ma pakiet com.example.notificationreader.v2, osobną historię i podpis lokalnym kluczem debug. Plik powstaje w app/build/outputs/apk/preview/. Aktualizacje w miejscu wymagają tego samego klucza. Kluczy podpisujących nie umieszczaj w repozytorium.

Na Debianie ARM w Termux/proot, jeśli używasz lokalnego aapt2, dopisz do ~/.gradle/gradle.properties poniższy wiersz po sprawdzeniu ścieżki.

```properties
android.aapt2FromMavenOverride=/usr/lib/android-sdk/build-tools/debian/aapt2
```

## Próba na telefonie

- Z TalkBack, powiększoną czcionką i w obu motywach przejdź przez trzy sekcje. Sprawdź nagłówki, stan przełączników i przycisk odświeżania.
- Oznacz wiadomość jako ważną, obróć ekran i wróć. Po ponownym uruchomieniu wyszukaj fragment tekstu z filtrem Ważne.
- Ustaw ciszę na najbliższe dwie minuty i wyślij powiadomienia przed, w trakcie i po zakończeniu. Sprawdź historię i odczyt.
- Porównaj próbkę głosu z ręcznym odczytem i nową wiadomością. W trybie samej nazwy sprawdź, czy przy automatycznym odczycie nie słychać nadawcy ani tekstu.
