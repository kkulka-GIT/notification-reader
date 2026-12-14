# Czytnik powiadomień

Aplikacja na Androida od wersji 8.0. Odczytuje powiadomienia po polsku za pomocą systemowej syntezy mowy. Przechowuje lokalnie do tysiąca ostatnich wpisów.

## Pierwsze uruchomienie

1. W **Ustawieniach** wybierz **Próba głosu**. Jeśli nic nie słychać, sprawdź polski głos w ustawieniach syntezy mowy telefonu i głośność multimediów.
2. Jeśli używasz głośnika w miejscu publicznym, włącz **Czytaj tylko nazwę aplikacji**. Domyślnie czytnik może wypowiedzieć nadawcę i treść wiadomości również przy zablokowanym ekranie.
3. Otwórz **Dostęp do powiadomień** i wybierz właściwą wersję czytnika. Dostęp daje aplikacji wgląd w prywatne powiadomienia. Jeśli masz dwie wersje, pozostaw odczyt włączony tylko w jednej.
4. Po otrzymaniu wiadomości wybierz **Ostatnie** i **Odśwież**. W **Szczegółach** możesz odczytać treść, przerwać ręczny odczyt, wyciszyć aplikację lub usunąć wpis. Systemowy przycisk Wstecz prowadzi do listy.

## Sterowanie odczytem

- **Ostatnie → Wstrzymaj odczyt** pozwala zrobić przerwę na kwadrans, pół godziny, godzinę albo dwie. Wybierz **Wznów teraz**, aby zakończyć przerwę wcześniej. Po terminie czytnik czyta nowe zdarzenia. Nie nadrabia zaległych.
- **Aplikacje → Pokaż powiadomienia** zawiera przełącznik dla konkretnego źródła. Wyciszenie zostaje po usunięciu historii. Możesz je cofnąć również w Ustawieniach.
- **Tylko wiadomości i e-maile** wykorzystuje kategorię Androida, dane wiadomości i listę rozpoznawanych aplikacji. Błędne oznaczenia przez nadawcę mogą wpływać na wynik.
- **Pomijaj podsumowania grup** domyślnie wycisza zbiorcze powiadomienia oznaczone przez Androida. Wyłącz tę opcję, jeśli aplikacja wysyła wyłącznie podsumowanie.
- Kolejne wiadomości o różnej treści mogą korzystać z tego samego identyfikatora. Czytnik tłumi powtórzenie tej samej treści z jednej aplikacji przez pięć sekund. Dotyczy to również dwóch identycznych wiadomości wysłanych celowo.

## Prywatność

Filtry, pauza i tryb samej nazwy dotyczą wyłącznie automatycznej mowy. Ręczny odczyt i historia mogą zawierać pełny tekst. Aby całkowicie zatrzymać odbiór, odbierz dostęp w Androidzie. Historię usuwa się osobno w Ustawieniach. Aplikacja nie wymaga uprawnienia do internetu. Dla pracy offline wybierz lokalny głos w silniku syntezy.

Diagnostyka jest domyślnie wyłączona. Po włączeniu przechowuje w pamięci do stu wpisów, potencjalnie z treścią wiadomości. Wyłączenie usuwa bufor. Skopiowany wcześniej tekst pozostaje w schowku.

## Budowanie

Wymagane są JDK 17, Gradle 8.10.2, Android SDK 34 i Build Tools 34.0.0. Ustaw ANDROID_HOME lub sdk.dir w local.properties. Repozytorium nie zawiera wrappera.

```sh
gradle testDebugUnitTest assembleDebug assemblePreview
```

Wariant preview ma osobny pakiet com.example.notificationreader.preview, własną historię i podpis lokalnym kluczem debug. Plik powstaje w app/build/outputs/apk/preview/. Aktualizacje w miejscu wymagają tego samego klucza.

Na Debianie ARM w Termux/proot, jeśli używasz lokalnego aapt2, dopisz do ~/.gradle/gradle.properties poniższy wiersz po sprawdzeniu ścieżki.

```properties
android.aapt2FromMavenOverride=/usr/lib/android-sdk/build-tools/debian/aapt2
```

## Próba na telefonie

- Z TalkBack i dużą czcionką przejdź przez trzy sekcje. Sprawdź odczyt etykiet, stanu przełączników i nagłówka. Otwórz szczegóły, obróć ekran i wróć do listy.
- Wyślij dwie różne wiadomości do tej samej rozmowy. Sprawdź obie wypowiedzi, potem wycisz aplikację i potwierdź, że trzecia wiadomość pojawia się tylko w historii.
- Podczas odczytu włącz pauzę i sprawdź, czy kolejka milknie. Po wznowieniu sprawdź nowe powiadomienie. W trybie samej nazwy zweryfikuj, że nie słychać nadawcy ani tekstu.
