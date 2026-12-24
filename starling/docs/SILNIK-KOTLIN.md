# Silnik w Kotlinie

Etap K2. Położenie wysyła nadal strona w ukrytym WebView. Android potrafi ją zamrozić,
i wtedy telefon milknie. W tym czasie wysyła za nią `CourierHost.kt` z silnikiem
z pakietu `engine`. Odbiorca nie widzi różnicy: ten sam członek kręgu, ten sam kanał,
ten sam format (`docs/PROTOCOL.md` bez zmian).

## Kiedy wysyła

Gdy wszystko naraz jest prawdą:

- strona dostała odczyt GPS i przez 10 sekund się nie odezwała, a jej okno nie jest na ekranie,
- od ostatniej wysyłki minął odstęp wybrany w ustawieniach,
- strona wcześniej przekazała dane i ich nie cofnęła,
- nie minął koniec udostępniania na czas,
- Tor jest wyłączony, bo Kotlin łączy się wprost.

Strona dalej jest budzona. Udostępnianie nie kończy się jako „zawieszone”, dopóki Kotlin
wysyła skutecznie.

## Co strona przekazuje

Po każdej własnej pozycji (`armCourier` w `main.js`), tylko do pamięci procesu:

- obecny klucz łańcucha, bez starszych, więc przekazanie nie otwiera przeszłości,
- kanał, adres przekaźnika, klucze publiczne, czas ostatniej wysyłki,
- pola wiadomości poza położeniem (`t`, `name`, `emoji`, `hue`, `mode`, `cadence`, `st`, `due`),
- ukryte miejsca. W nich, tak jak na stronie, wychodzi środek miejsca, a przy SOS prawdziwa pozycja.

Cofnięcie (`courierStop`): koniec udostępniania, blokada aplikacji, zmiana kręgu lub
kluczy, zmiana miejsc albo czasu, każda wiadomość „jestem bezpieczny” i pożegnanie.
Kotlin nie wysyła wtedy nic, dopóki strona nie przekaże danych od nowa.

## Klucze tożsamości

Klucze prywatne strony są nieeksportowalne: skrypt nie może ich odczytać. WebView
trzyma je jednak w prywatnym folderze aplikacji (`app_webview/.../IndexedDB`) w formacie
PKCS8. `KeyImport.kt` czyta je stamtąd i przyjmuje tylko te, które pasują do kluczy
publicznych tego członka. Dzięki temu telefon zostaje tą samą osobą: bez nowego
zaproszenia, z tym samym numerem bezpieczeństwa i historią rozmów.

Gdy odczyt się nie uda, strona zapisuje rekord jeszcze raz (do 3 prób). Potem wszystko
działa jak przed K2.

## Co to zmienia w modelu zagrożeń

- Klucz prywatny jest w pamięci procesu aplikacji, a nie tylko w procesie WebView.
  Na dysk nie trafia nic nowego.
- Nieeksportowalność chroni przed złośliwym skryptem na stronie i chroni dalej: strona nie
  dostaje kluczy od Kotlina. Przed kimś, kto czyta prywatne pliki aplikacji, nie chroniła nigdy.
- Przekaźnik widzi połączenie z systemowego klienta HTTP zamiast z WebView.

## Czego jeszcze nie ma

Kotlin tylko wysyła położenie. Wezwania, wiadomości i zmiany kluczy odbiera nadal strona.
Jeśli krąg zmieni klucze, gdy strona śpi, Kotlin wysyła na stary kanał, dopóki strona
się nie obudzi, tak jak dziś robi to strona.

Raport udostępniania pokazuje wiersz `Kotlin engine`: gotowość, liczbę wysłanych i nieudanych.
