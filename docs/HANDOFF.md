# Dziennik przekazań

Dopisuj nowe wpisy na górze. Każdy wpis: data, model, zadanie, co zrobiono, czego nie
zrobiono, co sprawdzono (i jak), co sprawdzono tylko przez czytanie, następny krok,
pytania do właściciela. Drugi model zaczyna od zera, więc pisz konkretnie.

---

## 2026-12-24, Claude, K2-1c: dolny pasek po aktualizacji i przegląd kodu (2.7.3)

- Testy JS przed: 1386, 1352 ok, 0 błędów, 34 pominięte. Po: 1388, 1354 ok, 0 błędów, 34 pominięte.
- Właściciel: „Jeszcze po aktualizacji apka otwiera się bez dolnego paska. Jak uruchomię ponownie to wraca pasek. Sprawdź, zrób code review, finalne poprawki i release”.
- Przyczyna: po aktualizacji udostępnianie wstaje w tle, bez okna. Strona mówi wtedy raz „pokaż pasek” (`setHome`), a most wykonywał to tylko przy otwartym oknie, więc polecenie przepadało. Tak samo mogło być po restarcie telefonu. Teraz stan pamięta `PageHost`.
- Przegląd zmian od 2.6.1 do 2.7.2, poprawione:
  - budzenie do sprawdzenia wezwań, które trafiło w trakcie wysyłki, mogło przepaść na kolejne 2 minuty (`listenDue`),
  - telefon, na którym Kotlin nie odczyta kluczy, przeszukiwał całą pamięć strony po każdej wysyłce. Teraz kończy po 4 próbach (`CourierHost.identityFor`),
  - `CourierHost.ready` mógł zostać włączony po zatrzymaniu (tylko raport, nic nie było wysyłane),
  - pasek znika razem ze stroną, gdy system ją zamknie, i nie leży na ekranie startowym.
- Znane, niezmienione: po karcie słabej baterii tempo wraca zawsze do „na żywo”, także gdy wcześniej było „co minutę”.
- Na telefonie: zaktualizuj przy włączonym udostępnianiu, odczekaj minutę i otwórz Blisko. Pasek ma być od razu.

## 2026-12-24, Claude, K2-1b: głośne wezwanie (2.7.2)

- Testy JS przed: 1383, 1349 ok, 0 błędów, 34 pominięte. Po: 1386, 1352 ok, 0 błędów, 34 pominięte.
- Właściciel: „To dzwonienie alarmowe coś nie działa”.
- Przyczyna: od 2.3 usługa budzi stronę co 2 minuty sygnałem `listen`, ale `geo.js` go nie znał i wyrzucał. Strona odpowiadała „gotowe”, więc telefon od razu zasypiał bez sprawdzenia wezwań. E2E wołał `__bliskoListen` wprost, z pominięciem tej drogi, dlatego tego nie wykrył.
- Nowy test w `geo.test.mjs` bierze listę sygnałów z `LocationService.kt` i sprawdza, że strona rozumie każdy.
- Druga usterka: budzenie było pomijane, gdy odczyt pozycji przyszedł w ostatnich 30 sekundach, choć większość odczytów niczego nie wysyła. Trzecia: odpytanie po obudzeniu było pomijane, gdy poprzednie było niedawno, i nie czekało na to, które już trwa (`poller.listen`).
- Dźwięk (`Find.kt`): budzik telefonu, dzwonek, dowolny dźwięk systemu, na końcu ton z samego telefonu, do tego powiadomienie wibruje do skutku. Bez nowych uprawnień. Wcześniej błąd pierwszego dźwięku oznaczał ciszę.
- Android 17 ogranicza dźwięk w tle, ale nie aplikacji z działającą usługą, a wezwanie działa tylko podczas udostępniania. Sprawdzone tylko w dokumentacji.
- Raport ma wiersze `Woken to hear the circle` i `Last ring on this phone`.
- Emulator (Android 15): bez ustawionego budzika i dzwonka dzwoni dźwięk systemowy albo ton zapasowy, głośność budzika idzie na 7 z 7 i po wyciszeniu wraca. Stary kod w takim układzie najpewniej by milczał. Tego, czy ton słychać, emulator nie pokaże.
- Niesprawdzone: prawdziwe telefony, zużycie baterii.
- Na telefonie: zaktualizuj oba, zablokuj drugi na 10 minut, potem na mapie wybierz osobę, „Telefon”, „Zadzwoń głośno”. Powinien zadzwonić w ciągu około 2 minut.

## 2026-12-24, Claude, K2-1a: telefon, który wysyła co 5 minut, mówi o tym (2.7.1)

- Testy JS przed: 1381, 1347 ok, 0 błędów, 34 pominięte. Po: 1383, 1349 ok, 0 błędów, 34 pominięte.
- Raporty właściciela z trzech telefonów na 2.7.0: silnik w Kotlinie wszędzie gotowy (odczyt kluczy działa na prawdziwych telefonach, Android 14, 16 i 17), 0 wysyłek, bo strona za każdym razem dała się obudzić.
- Telefon dziecka: 1 pozycja w 2 minuty, tylko odczyty `fused`, „Steady sending is on”. To tempo „co 5 minut” z równym wysyłaniem: bez GPS i bez wysyłki w ruchu. Oba ustawienia były schowane w starych ustawieniach.
- Prawdopodobne źródło tempa: przycisk „Co 5 minut” na karcie słabej baterii zmieniał je na stałe. Teraz wraca do „na żywo” od 30% baterii.
- Ustawienia, Udostępnianie: „Wysyłaj pozycję” i „Równe odstępy”. Karta na mapie „Twoja rodzina widzi Cię z opóźnieniem” z przyciskiem „Wysyłaj na żywo”.
- Poprawka: natywne ustawienia pokazywały dokładność domyślną zamiast dokładności kręgu.
- Raport ma wiersz `Sends every`.
- Na telefonie: na telefonie dziecka otwórz Blisko i dotknij „Wysyłaj na żywo”.

## 2026-12-24, Claude, K2-1: Kotlin wysyła położenie za uśpioną stronę (2.7.0)

- Testy JS przed: 1381, 1347 ok, 0 błędów, 34 pominięte. Po: 1381, 1347 ok, 0 błędów, 34 pominięte. Testy Kotlina: 30, zielone. E2E `native_home` z nowym sprawdzeniem przekazania i cofnięcia.
- Opis działania i granic: `starling/docs/SILNIK-KOTLIN.md`.
- Kłopot z kluczami z wpisu K1 rozwiązany: WebView trzyma je w plikach aplikacji, więc Kotlin je odczytuje i telefon zostaje tą samą osobą. Decyzja właściciela nie jest potrzebna.
- Sprawdzone na emulatorze (Android 15, WebView 124, klucz P-256): odczyt kluczy, podpis i szyfrowanie zgodne w obie strony.
- Sprawdzone na komputerze z lokalnym przekaźnikiem (Chromium 159, klucz Ed25519): strona A przekazała dane i została zamknięta, Kotlin wysłał pozycję, strona B pokazała ją jako „na żywo”. To była jednorazowa próba, nie test w repo.
- Niesprawdzone: prawdziwy telefon z zamrożoną stroną, zużycie baterii, odczyt kluczy z baz, które WebView już uporządkował do plików `.ldb`.
- BouncyCastle wchodzi do APK (licencja MIT).
- Na telefonie: zaktualizuj oba, włącz udostępnianie, zablokuj drugi na 15 minut i przejdź się z nim. Potem Ustawienia, Zaawansowane, raport udostępniania: wiersz `Kotlin engine`.

## 2026-12-24, Claude, K1: szyfrowanie w Kotlinie (2.6.1)

- Testy JS przed: 1381, 1347 ok, 0 błędów, 34 pominięte. Po: 1381, 1347 ok, 0 błędów, 34 pominięte. Nowe testy Kotlina: 24, zielone.
- Właściciel: „Wdrażaj całość”, czyli przejście z silnika JS na Kotlin w etapach K1 do K5 (`docs/PLAN.md`).
- Nowy pakiet `app.starlingmap.engine` bez klas Androida: `Json`, `Wire`, `Crypto`, `Ratchet`, `Rekey`, `Membership`. Odpowiada plikom `wire.js`, `crypto.js`, `ratchet.js`, `rekey.js`, `membership.js`. Pliki zamrożone i `PROTOCOL.md` bez zmian.
- Testy czytają te same `test/vectors/*.json` co strona. Szyfrogram i podpis z Kotlina są identyczne co do bajta z nagranymi. Zapis JSON porównany jednorazowo z `JSON.stringify` na losowych liczbach i napisach, bez różnic.
- Aplikacja jeszcze tego kodu nie używa. R8 powinien go wyciąć z APK.
- Nowa zależność: BouncyCastle 1.87 (licencja MIT), tylko dla Ed25519, bo Android ma go dopiero od wersji 13. Gdy kod wejdzie do użycia (K2), trzeba dodać ją do informacji o licencjach.
- Ważne dla K2: klucze prywatne tożsamości są w IndexedDB jako nieeksportowalne klucze WebCrypto. Silnik w Kotlinie ich nie odczyta. Trzeba innej drogi niż kopiowanie kluczy, np. nowa tożsamość wpuszczona do kręgu przez starą. Do decyzji właściciela przed K2.
- Ważne dla K5: `ios/` używa tej samej strony, więc jej usunięcie wymaga decyzji D3.
- Na telefonie: nic nowego nie widać. Po aktualizacji mapa, czat i wezwanie mają działać jak w 2.6.0.

## 2026-12-24, Claude, R8: grupa na mapie i porządki (2.6.0)

- Testy przed: 1381, 1347 ok, 0 błędów. Po: 1381, 1347 ok, 0 błędów, 34 pominięte. E2E zielone: `native_home` (nowe: grupa), `child_mode`, `chat`, `shared_places`, `wrapper`, `qrscan`, `sheet_drag`, `card_fold`, `share_resume`.
- Właściciel: osoby w domu stały na mapie obok siebie tak szeroko, że wyglądało to na różne ulice. Pomysł właściciela: „jako grupę pokazać i ile osób w danym miejscu, po kliknięciu pokazują się osoby, rozsuwają”.
- Grupa (`map.js`): jedna pinezka z twarzami i podpisem „Dom, 3 osoby”. Dotknięcie rozsuwa osoby, dotknięcie mapy lub podpisu składa. Osoba z SOS zawsze ma własną pinezkę.
- Usunięte: strona reklamowa Starlinga z `index.html` (linki do ich sklepu i innych aplikacji, opis niezgodny z Blisko), jej style, grafiki, `sitemap.xml`, 39 starych zrzutów, nieużywane funkcje. Informacja o Starlingu i licencji zostaje w Ustawienia, Aplikacja oraz w README.
- Demo w aplikacji używa nowego panelu.
- Test `qrscan` nie przechodził już przed tą zmianą, bo nie rozwijał numerów bezpieczeństwa. Poprawiony test, nie aplikacja. `share_resume` raz nie przeszedł przy czterech testach naraz, osobno przeszedł dwa razy.
- Zostaje: stary arkusz i karta osoby w kodzie strony. W aplikacji już się nie pokazują, ale korzysta z nich wersja w przeglądarce i testy E2E. Katalog `ios/` zostaje do decyzji D3.
- Na telefonie: w domu na mapie jest jedna pinezka z liczbą osób. Dotknij jej, osoby się rozsuną. Dotknij mapy, złożą się.

## 2026-12-24, Claude, R7: jeden wygląd mapy, dokładniejsza pozycja w domu (2.5.0)

- Testy przed: 1376, 1342 ok, 0 błędów. Po: 1381, 1347 ok, 0 błędów, 34 pominięte. E2E `native_home` i `child_mode` zielone.
- Właściciel: „Jakaś dziwna hybryda wyglądu”, „lokalizacja niezbyt dokładna jest, jesteśmy w domu a każdy gdzie indziej”.
- Wygląd: stary arkusz wracał przy każdym ostrzeżeniu, przy własnym SOS, pod oknami dialogowymi i po „Więcej”. Komenda `home.more` usunięta. Panel sam pokazuje ostrzeżenia z przyciskami (`alerts`, `alert.act`), aktywny SOS z odwołaniem, minutnik i udostępnianie na czas. Karta osoby ma nawigację, odległość, dokładność i numer bezpieczeństwa.
- Udostępnianie na czas w trybie dziecka wymaga PIN-u, bo samo się wyłącza.
- Pozycja, nadawca: telefon, który znieruchomiał, bierze jeden dokładny odczyt (potem najwyżej co 15 minut, dopóki błąd jest większy niż 20 m), a kolejne odczyty uśrednia (`fixgate.js`), zamiast skakać za każdym.
- Pozycja, mapa: osoba w spoczynku, której odczyt mieści się w błędzie od środka zapisanego miejsca (40 do 120 m), jest rysowana w tym miejscu, obok pozostałych (`gatherPoint`). To tylko rysowanie. Historia, alerty i wysyłane dane mają prawdziwy odczyt. SOS jest zawsze rysowany tam, gdzie jest.
- Przyczyny rozrzutu wynikają z kodu. Poprawa dokładności i zużycie baterii niezmierzone na prawdziwych telefonach.
- Na telefonie: zaktualizuj wszystkie. W domu osoby stoją obok siebie w miejscu „Dom”. Rozwiń osobę: jest „Prowadź do tej osoby” i dokładność. Przytrzymaj SOS i odwołaj go w panelu.

## 2026-12-23, Claude, R6-1: nowy PIN rodzica z telefonu rodzica (2.4.0)

- Testy przed: 1375, 1341 ok, 0 błędów. Po: 1376, 1342 ok, 0 błędów, 34 pominięte. E2E `native_home` rozszerzone o zmianę PIN-u.
- Właściciel zapomniał PIN-u na telefonie córki i wybrał na karcie „Dodaj reset z mojego telefonu”.
- Nowe polecenie `op: "pin"` w `t: "phone"` (`starling/docs/PHONE.md`): niesie sól i skrót, nigdy sam PIN. Przyjmuje je tylko telefon w trybie dziecka. Tryb dziecka i blokady administratora zostają włączone.
- Granica: PIN zmieni każdy z rodziny, kto sam nie ma trybu dziecka. Krótki PIN da się odgadnąć ze skrótu, który widzi krąg.
- Na telefonie: zaktualizuj oba. Dotknij dziecka, rozwiń panel, Znajdź telefon, PIN rodzica, wpisz nowy. Po około 2 minutach sprawdź go na telefonie dziecka.

## 2026-12-23, Claude, R5: pewne wezwanie, ochrona przed zamknięciem, mój profil (2.3.0)

- Testy przed: 1372, 1338 ok, 0 błędów. Po: 1375, 1341 ok, 0 błędów, 34 pominięte. E2E `native_home` rozszerzone o drugie wezwanie, nasłuch na żądanie i profil.
- Właściciel: „Zadzwonił raz, wiadomości nie przyszły”, „Nie szło odklikać, menu się nie uaktualniało”, „Nie widzę też ustawień swojego profilu”, „Zaimplementuj najnowsze funkcje chroniące aplikacje przed zamknięciem”.
- Przyczyna u wysyłającego: ekran „Telefon” to osobne okno, więc strona z silnikiem była ukryta i Chromium ją zamrażał. Polecenia czekały, a ekran pokazywał stary stan. Teraz strona działa, dopóki otwarty jest dowolny ekran Blisko (`PageHost.onScreen`).
- Przyczyna u odbiorcy: leżący telefon budził stronę zegarem, który w uśpieniu stoi. Teraz co 2 minuty budzi go dokładny alarm (`Alarms.kt`, `onListen`). Wezwanie jest ważne 30 minut, a nieodebrane jest opisane.
- Ochrona: strażnik na dokładnym alarmie, krótki strażnik także po zamknięciu z listy, wykrycie siłowego zatrzymania (Android 15) i wyłączonego Autostartu (Xiaomi), ekran z krokami (`Protection.kt`, `ProtectionPage.kt`), ukrycie na liście ostatnich, u właściciela urządzenia `setUserControlDisabledPackages`.
- Nowe uprawnienia: `USE_EXACT_ALARM` (Android 13+), `SCHEDULE_EXACT_ALARM` (do Androida 12).
- Obie przyczyny wynikają z kodu. Emulator (Android 15) przez 100 sekund nie zamroził strony ani po poprawce, ani po wyłączeniu jej, więc potwierdzi je dopiero prawdziwy telefon.
- Granica: po siłowym zatrzymaniu żadna aplikacja nie wstaje sama. Zużycie baterii przez budzenie co 2 minuty niezmierzone. Odczyt Autostartu i okna nad blokadą na HyperOS niesprawdzony na prawdziwym telefonie.
- Na telefonie: zaktualizuj oba. Ustawienia, Ochrona przed zamknięciem, przejdź kroki. Zostaw drugi telefon zablokowany na 10 minut, zadzwoń, odwołaj, wyślij wiadomość. Zmień emoji w Ustawienia, Mój profil.

## 2026-12-23, Claude, R4: szukanie telefonu, stan telefonów, dojazd, tydzień, szybkie odpowiedzi (2.2.0)

- Testy przed: 1356, 1322 ok, 0 błędów. Po: 1372, 1338 ok, 0 błędów, 34 pominięte. E2E `native_home` rozszerzone o wezwanie, wiadomość dla znalazcy, szybką odpowiedź i tydzień, zielone.
- Właściciel: „Wdrażaj wszystko plus, w razie zguby inny członek rodziny może na ekranie blokady wysłać numer tel. i informacje z prośbą o kontakt”.
- Nowy rodzaj wiadomości `t: "phone"` (`phone.js`, opis w `starling/docs/PHONE.md`). Idzie tą samą drogą co czat i miejsca. Pliki zamrożone bez zmian, więc `PROTOCOL.md` jeszcze o niej nie wspomina.
- Wezwanie (`Find.kt`): dźwięk budzika na pełnej głośności przez 3 minuty, potem głośność wraca. Wiadomość dla znalazcy: powiadomienie i ekran nad blokadą (`FindActivity`), przeżywa restart. Nowe uprawnienie `USE_FULL_SCREEN_INTENT`.
- Stan telefonów: każdy telefon mówi kręgowi, co może mu przeszkadzać (kod z `sharehealth.js` i zapis o zamknięciu przez system). Wskazówki zależą od producenta.
- Czas dojazdu (`eta.js`): z tego, jak szybko maleje odległość do zapisanego miejsca. Bez serwisu map.
- Szybkie odpowiedzi (`QuickReply.kt`) wymagają odblokowania, tak jak check-in w powiadomieniu.
- Tydzień (`week.js`): z historii na tym telefonie. Czas poza domem liczy się od miejsca o nazwie „Dom”.
- Granica: wszystko działa, gdy na drugim telefonie jest 2.2 i Blisko działa w tle. Starsze wersje pomijają te wiadomości.
- Na telefonie: zaktualizuj dwa telefony, dotknij osoby, rozwiń panel, Znajdź telefon. Wycisz i zablokuj drugi telefon, zadzwoń, potem wyślij numer.

## 2026-12-23, Claude, R3-5: wydanie 2.1.0 na main

- Testy przed: 1356, 1322 ok, 0 błędów. Po: 1356, 1322 ok, 0 błędów, 34 pominięte.
- Właściciel: „Wypchnij tą wersję do obtainium, nie ma sensu tych testowych”. Kod jest ten sam co w wersji testowej 2.1.0-120.
- Od teraz bez osobnych wersji testowych: branch od `main`, PR do `main`, scalenie wydaje APK dla Obtainium. `wydanie/2.0` nie jest już używane.
- Niesprawdzone na prawdziwym telefonie: alert o spóźnieniu przy zablokowanym ekranie, widżet, bateria.
- Na telefonie: odśwież Blisko w Obtainium, zainstaluj 2.1.0, sprawdź krąg i czat.

## 2026-12-23, Claude, R3-1 do R3-4: alert o spóźnieniu, zaawansowane, widżet, mniejsze APK (2.1.0)

- Testy przed: 1354, 1320 ok, 0 błędów. Po: 1356, 1322 ok, 0 błędów, 34 pominięte. E2E `native_home` rozszerzone i zielone.
- Właściciel: „Rób wszystkie 4”, a o kodzie pod przymusem: „Usuń”.
- Alert o spóźnieniu (`late.js`): w edycji miejsca włącza się „Powiadom, gdy kogoś nie ma na czas”, wybiera osoby, godzinę i dni. O tej godzinie telefon sprawdza ostatnie pozycje. Osoba gdzie indziej to „nie jest w miejscu”, brak świeżego sygnału przez 5 minut to „nie wiadomo”. Mówi raz dziennie na osobę. Oczekiwanie nie wychodzi z telefonu, także przy wspólnym miejscu. Protokół bez zmian.
- Granica: liczy strona w tle, więc działa wtedy, gdy powiadomienia o przyjściu, czyli gdy telefon rodzica sam udostępnia lokalizację. Obudzony ponad godzinę po terminie milczy.
- Zaawansowane: osobny ekran z krótkimi wierszami. Każdy otwiera tylko swoją grupę ustawień webowych, a zamknięcie wraca do ustawień. Tor widać tylko tam, gdzie jest już włączony.
- Kod pod przymusem usunięty z kodu, tłumaczeń i dokumentacji. Kod zapisany przez starszą wersję jest kasowany przy starcie, więc nic już nie wyczyści telefonu. Zwykła blokada zostaje.
- Widżet (`FamilyWidget.kt`): do czterech osób, miejsce, godzina ostatniego sygnału, bateria. Nic nie zapisuje, bierze ostatnią migawkę silnika. Przy zablokowanej aplikacji i po wyczyszczeniu nie pokazuje nikogo. Dodaje się go z Ustawienia, Wygląd.
- APK: R8 wycina nieużywany kod bibliotek (`proguard-rules.pro`), nazwy zostają czytelne.
- Na telefonie: Miejsca, wybierz miejsce, włącz alert z godziną za dwie minuty dla kogoś, kto jest gdzie indziej. Dodaj widżet. Przejdź Ustawienia, Aplikacja, Zaawansowane.

## 2026-12-23, Claude, R2-10: wydanie 2.0.0 na main

- Testy przed: 1354, 1320 ok, 0 błędów. Po: 1354, 1320 ok, 0 błędów, 34 pominięte.
- Właściciel po wersji testowej 115: „Jest ok, możemy wypchnąć tą wersję na Main”. Całe `wydanie/2.0` (PR #46 do #58) idzie na `main` z numerem `2.0.0`.
- Zmienione tylko: numer wersji, `sw.js`, plan i instrukcja dla rodziny (nowe miejsca ustawień).
- Protokół, szyfrowanie i serwer bez zmian, więc telefony z 0.22 i 2.0 działają w jednym kręgu. Serwera nie trzeba aktualizować.
- Następne zadania: nowy branch od `main`. `wydanie/2.0` trzeba najpierw zrównać z `main`, jeśli ma znowu dawać wersje testowe.
- Na telefonie: w Obtainium odśwież Blisko, zainstaluj 2.0.0, sprawdź, że krąg i czat zostały, potem Ustawienia, Aplikacja, Sprawdź aktualizację.

## 2026-12-23, Claude, R2-9: chowany panel i mapa w historii tras

- Testy przed: 1351, 1317 ok, 0 błędów. Po: 1354, 1320 ok, 0 błędów, 34 pominięte.
- Właściciel po wersji 112: „za dużo miejsca zajmuje dolny panel, może trzeba zrobić chowany? Historia tras nie ma mapy”.
- Panel (`ui/HomeDock.kt`) startuje zwinięty: osoby w jednym rzędzie, SOS i pasek zakładek. Przeciągnięcie w górę albo dotknięcie uchwytu rozwija go, w dół zwija. Telefon pamięta wybór. Kłopot z udostępnianiem widać też w zwiniętym.
- Rozwinięty ma przycisk „Więcej” (minutnik, danie znaku). Panel osoby jest niższy, szczegóły pokazuje po rozwinięciu, wraca się krzyżykiem.
- Historia: prawdziwa mapa (`ui/RouteMap.kt`, `app/route.html`, `app/js/routeview.js`). Kolor trasy według prędkości, przerywana linia to cisza ponad 10 minut, postoje mają numery. Dotknięcie postoju albo drogi przybliża je na mapie. Osobny WebView bez mostka do silnika dostaje tylko punkty osoby na ekranie. Styl „Offline” nie pobiera niczego.
- „Pokaż wszystkich” zostawia miejsce na całą pinezkę pod górnym paskiem i liczy wysokość panelu.
- Na telefonie: zwiń i rozwiń panel, dotknij osoby, Trasa, dotknij postoju, przesuń mapę.

## 2026-12-23, Claude, R2-8: nowy wygląd wszystkich ekranów, nowa mapa, czat jako lista

- Testy przed: 1351, 1317 ok, 0 błędów. Po: 1351, 1317 ok, 0 błędów, 34 pominięte. Do tego e2e: ekran główny, czat, arkusz, karta osoby, tryb dziecka, wspólne miejsca.
- Właściciel po teście wersji 110: „interfejs nadal mało atrakcyjny” i „mapa też”. Wybrał z makiet „Nowa, czysta mapa” i czat „Lista rozmów”.
- Mapa: `mapstyle.js` i MapLibre GL rysują dane OpenFreeMap we własnych kolorach, jasnych i ciemnych. Gdy to się nie uda (brak WebGL2, 9 s bez kafelka), wracają obrazki OpenStreetMap. Decyzja D9, opis w `app/privacy.html`.
- Osoby na mapie to pinezki z emoji. Osoby w jednym miejscu stoją obok siebie zamiast na sobie.
- Compose: nowe kolory i gradienty (`BliskoTheme.kt`, obiekt `Look`), pływający panel z kartami osób i pierścieniem baterii, panel osoby, ustawienia z kolorowymi ikonami, historia, pasek zakładek.
- Czat (`chatview.js`): najpierw lista rozmów (cała rodzina, tylko we dwoje), potem rozmowa na cały ekran. Cofanie wraca do listy. Na liście nic nie jest oznaczane jako przeczytane.
- Miejsca: jedno otwarte miejsce zajmuje całą stronę, cofanie wraca do listy.
- Przyciski wyboru w ustawieniach webowych nie ucinają już słów.
- Czat, miejsca, krąg, alarm i „Zaawansowane” są nadal stronami w WebView, ale w tym samym wyglądzie.
- Sprawdzone zrzutami: emulator Androida (jasny, ciemny, duża czcionka) i mapa z prawdziwymi kafelkami. Niesprawdzone: prawdziwy telefon, zużycie baterii przez nową mapę.
- Na telefonie: otwórz mapę w jasnym i ciemnym motywie, dotknij osoby, otwórz Czat i jedną rozmowę, cofnij, otwórz Miejsca i jedno miejsce, potem Ustawienia i Historię.

## 2026-12-23, Claude, R2-7: ekran główny i ustawienia według wybranej makiety

- Testy przed: 1350, 1316 ok, 0 błędów. Po: 1351, 1317 ok, 0 błędów, 34 pominięte.
- Właściciel wybrał z makiet wariant „Panel z listą osób”. Ekran główny (`ui/HomeDock.kt`) jest teraz stały, bez przełącznika próbnego: wiersze osób (imię, pod nim miejsce z ikoną, bateria), przełącznik „Rodzina Cię widzi”, SOS (przytrzymaj 1,5 s), pasek Mapa, Czat, Miejsca, Ustawienia. Dotknięcie osoby otwiera jej panel: Napisz, Zapytaj, czy OK, Trasa.
- Gdy lokalizacja jest wyłączona albo nic nie dociera do rodziny, panel mówi to zamiast „Rodzina Cię widzi” (`note` w migawce silnika).
- Ustawienia (`ui/SettingsActivity.kt`): krótkie menu i osobny ekran dla każdej z siedmiu kategorii, cofanie wraca do menu.
- „Zezwalaj na zrzuty ekranu” w Bezpieczeństwie (`Screens.kt`), domyślnie wyłączone. Historia i ustawienia też są teraz chronione przed zrzutami.
- Osobna lista rodziny (`FamilyActivity`) usunięta, zastępuje ją panel.
- Wypadek i upadek: gdy powiadomienia są wyłączone, telefon nie może zapytać, więc nie wysyła SOS (wcześniej wysłałby bez pytania).
- Fonty Figtree i Bricolage Grotesque (OFL, licencje w `app/vendor/fonts`) w `res/font`.
- Nowe komendy silnika: `member.unfocus`, `member.ask`, `map.style`. Protokół bez zmian.
- Sprawdzone zrzutami z emulatora w CI (jasny, ciemny, duża czcionka) na zmyślonych danych. Niesprawdzone: prawdziwy telefon z prawdziwym kręgiem, wykrywanie upadku przy zgaszonym ekranie.
- Czat, miejsca, alarm i krąg są nadal ekranami webowymi.
- Na telefonie: otwórz aplikację, dotknij osoby, „Wróć do mapy”, potem Ustawienia i każda kategoria.

## 2026-12-23, Claude: wersje testowe 2.0 jako pre-release

- Testy bez zmian (zmiana tylko w CI): 1350, 1316 ok, 0 błędów.
- Każdy push do `wydanie/2.0` publikuje podpisany APK jako pre-release `test-apk-…` (bez „latest”). Obtainium domyślnie i przycisk aktualizacji w aplikacji pomijają pre-release, więc telefony rodziny go nie dostaną.
- Plik zawiera to samo co zwykłe wydania (APK), bez `app-version.json`.

## 2026-12-23, Claude, R2-5b: nowy ekran główny (próbny)

- Testy przed: 1349, 1315 ok, 0 błędów. Po: 1350, 1316 ok, 0 błędów, 34 pominięte.
- `ui/HomeDock.kt`: szklany panel Compose nad mapą: nazwa kręgu, stan udostępniania, SOS (przytrzymaj 1,5 s), awatary osób (dotknięcie pokazuje osobę na mapie), przyciski Rodzina, Czat, Miejsca, Więcej.
- Strona chowa wtedy swój arkusz i pasek kart (`body.native-home`). Wraca do nich sama przy każdej karcie alertu, SOS, oknie, wybranej osobie, innej karcie i blokadzie. „Więcej” pokazuje webowy arkusz do czasu, aż zsuniesz go w dół.
- Za przełącznikiem w ustawieniach: Wygląd, „Nowy ekran główny (próbny)”, domyślnie wyłączony. Domyślnie włączę go po teście na telefonie.
- Nowe komendy silnika: `tab.open` (map, chat, places, circle), `home.more`.
- Na telefonie: włącz przełącznik, wróć do mapy. Panel na dole, przytrzymanie SOS wysyła SOS i panel znika, pokazuje się karta SOS.

## 2026-12-23, Claude, R2-5a: lista rodziny w Compose

- Testy przed: 1347, 1313 ok, 0 błędów. Po: 1349, 1315 ok, 0 błędów, 34 pominięte.
- `ui/FamilyActivity.kt`: karty osób (status, miejsce, kiedy, bateria, dopisek), przyciski Mapa, Historia, Czat. SOS na górze listy w czerwonej karcie. Na górze karta udostępniania.
- Wejście: nowy przycisk na mapie (ikona osób) i „Lista rodziny” w ustawieniach.
- Podział reszty R2-5: (b) ekran główny Compose z mapą Leaflet w WebView pod spodem i szklanym panelem zamiast webowego arkusza, za przełącznikiem „Nowy ekran główny”; (c) czat i miejsca w Compose. Mapa natywna (MapLibre) dopiero po testach na telefonie, bo zmienia źródło kafelków.
- Na telefonie: na mapie dotknij ikony osób, sprawdź listę, „Mapa” wraca do mapy na tej osobie.

## 2026-12-23, Claude, R2-6 część 2: wyłączona lokalizacja

- Testy przed: 1346, 1312 ok, 0 błędów. Po: 1347, 1313 ok, 0 błędów, 34 pominięte.
- Gdy dziecko wyłączy lokalizację, telefon wysyła raz wiadomość bez pozycji z dopiskiem „Lokalizacja wyłączona”. Kropka nie udaje wtedy aktualnej pozycji. Protokół bez zmian, starsze wersje pokażą sam dopisek.
- U rodzica powiadomienie „{imię}: lokalizacja wyłączona”, tylko przy zmianie, którą widział. Znika, gdy dopisek zniknie.
- Wyłączenie telefonu dalej sygnalizuje istniejący alert „Brak sygnału od…” i alert słabej baterii.
- Na telefonie: dziecko udostępnia, wyłącza lokalizację w szybkich ustawieniach. U rodzica pojawia się powiadomienie.

## 2026-12-23, Claude, R2-6 część 1: wypadek i upadek

- Testy przed: 1343, 1309 ok, 0 błędów, 34 pominięte. Po: 1346, 1312 ok, 0 błędów, 34 pominięte. Do tego `DangerLogicTest` (JVM, w CI).
- `Danger.kt`: akcelerometr tylko gdy telefon udostępnia lokalizację. Wypadek: uderzenie od 4 g przy prędkości od 25 km/h i zatrzymanie w 20 s. Upadek (domyślnie wyłączony): spadek, uderzenie, 10 s bezruchu.
- Najpierw powiadomienie z odliczaniem 30 s i przyciskiem „Nic mi nie jest”. Bez odpowiedzi strona wysyła zwykłe SOS z dopiskiem `st` „Możliwy wypadek” lub „Możliwy upadek”. Bez nowego rodzaju wiadomości i bez zmiany protokołu.
- U rodzica dopisek trafia do karty SOS i powiadomienia (tylko te dwa stałe teksty, nigdy dowolny dopisek).
- Ustawienia: grupa „Wypadek i upadek”.
- Na telefonie: włącz udostępnianie, w ustawieniach włącz „Wykrywaj upadek”, upuść telefon na łóżko i zostaw go 10 s. Powinno pojawić się pytanie. „Nic mi nie jest” je zamyka, brak odpowiedzi wysyła SOS.

## 2026-12-23, Claude, R2-3: historia podróży do 30 dni

- Gdzie: tylko na telefonie. Relay obcina ślad do 240 punktów na osobę (`TRAIL_CAP`), a ratchet kasuje klucze starszych okien, więc z serwera nie da się odczytać 30 dni. Każdy telefon zapisuje to, co sam odebrał (i swoje pozycje), bez zmian w protokole.
- Zrobiono: `app/js/history.js` (czyste funkcje: dzień według lokalnego kalendarza, przerzedzanie: punkt co 25 m albo co 5 min, limit 3000 punktów na osobę i dzień, łączenie, wygasanie po 1, 7 albo 30 dniach). `main.js`: zapis per krąg i dzień (`hist:<krąg>:<dzień>`, indeks `histIndex:<krąg>`), co minutę, z tą samą zasadą co archiwum czatu: przy blokadzie aplikacji szyfrowane kluczem skarbca (`sealUnderVault`), bez blokady w prywatnej pamięci aplikacji. Przy blokadzie dane wychodzą z pamięci; przy odblokowaniu sprzątane są dni po terminie i kręgi, których już nie ma, a jawne dni są szyfrowane, jeśli blokada doszła później. Ustawienie `historyDays` (domyślnie 30). Polecenie `history.clear`, zapytania `history.days` i `history.day` przez `__bliskoEngine.query` i `StarlingNative.onEngineReply`. `timeline.js`: parametr `max`.
- Android: `ui/HistoryActivity.kt` (Compose, szklany pasek): wybór dnia i osoby, szkic trasy (Canvas, bez kafelków mapy), lista postojów i przejazdów (czas, km, maks. km/h). W ustawieniach grupa „Historia podróży” (pokaż, ile dni pamiętać, wyczyść dwoma dotknięciami). Na karcie osoby w WebView przycisk „Historia podróży”.
- Ograniczenia, mówione też w interfejsie: telefon wyłączony dłużej niż okno historii kręgu (ustawienie Historia, domyślnie 1 godzina) ma dziurę; do 60 s punktów może przepaść przy zablokowaniu aplikacji. Bez blokady aplikacji historia nie ma własnego szyfrowania (chroni ją szyfrowanie Androida), tak jak dziś czat.
- Testy przed zmianą: 1336, 1302 zaliczone, 0 błędów, 34 pominięte. Po zmianie: 1343, 1309 zaliczone, 0 błędów, 34 pominięte (nowy `test/history.test.mjs`). Kotlin sprawdzi CI.
- Następny krok: R2-6 niebezpieczne zdarzenia i alerty dziecka; potem mapa w Compose (MapLibre).

## 2026-12-23, Claude, R2-1: aktualizacja aplikacji z ustawień

- Źródło: GitHub Releases (wybór koordynatora wg rekomendacji z przeglądu, właściciel jeszcze nie potwierdził). Sprawdzone: `releases/latest/download/app-version.json` pobiera się bez tokenu (HTTP 200, repo publiczne). Zmiana źródła: zmienna `UPDATE_BASE` przy budowie (`build.gradle.kts`, `BuildConfig.UPDATE_BASE`).
- Zrobiono: `Updater.kt` (sprawdzenie wersji, pobranie, SHA-256, ten sam pakiet i ten sam certyfikat, `PackageInstaller` z `USER_ACTION_REQUIRED`), `UpdateReceiver` (nieeksportowany, otwiera systemowe potwierdzenie). Uprawnienie `REQUEST_INSTALL_PACKAGES` (dopisane do listy w CI). Wiersz „Sprawdź aktualizację” w ekranie ustawień Compose, z paskiem postępu i przejściem do zgody „Instaluj nieznane aplikacje”. CI dopisuje do `app-version.json` pola `apk` i `sha256`; `apkUrl` zostaje dla telefonów 0.22. Opis w `docs/PODPIS-APK.md`, z wyjątkiem od zasady prywatności.
- Czego nie zrobiono: sprawdzania w tle i powiadomienia o nowej wersji. Nie sprawdzone na telefonie: działa dopiero, gdy na GitHubie jest wydanie nowsze niż zainstalowane i z polami `apk`/`sha256`, czyli od pierwszego wydania 2.0.
- Testy przed zmianą: 1332, 1298 zaliczone, 0 błędów, 34 pominięte. Po zmianie: 1336, 1302 zaliczone, 0 błędów, 34 pominięte (nowy `test/updater-source.test.mjs`).
- Następny krok: R2-3 historia 30 dni.

## 2026-12-23, Claude, R2-5 i R2-2: pierwszy ekran Compose (ustawienia)

- Zrobiono: Compose w Androidzie (wtyczka `org.jetbrains.kotlin.plugin.compose` 2.2.10, czyli Kotlin, który niesie AGP 9.3; BOM Compose, Material 3, `activity-compose`, Haze do efektu szkła). `compileSdk` 37.1, bo wymagają tego Compose 1.13 i Haze 1.7; `targetSdk` zostaje 36. Nowy `ui/SettingsActivity.kt` (Compose) i `ui/BliskoTheme.kt` (kolory z `tokens.css`): ustawienia w grupach Udostępnianie, Powiadomienia i alerty, Rodzina, Bezpieczeństwo, Wygląd, O aplikacji (wersja, wzmianka o Starlingu i licencji), pasek u góry ze szkłem. Zmiany idą przez `Engine.command("settings.set")`, więc `engine.js` dalej pilnuje dozwolonych kluczy i wartości. Rodzina, blokada i Zaawansowane otwierają stary arkusz w WebView na danej grupie (`settings.web`).
- `main.js`: `openSettings` na Androidzie z nowym mostkiem otwiera ekran natywny, ale dopiero po PIN-ie trybu dziecka (test w `engine.test.mjs`). Demo i otwarcie z `focus` dalej idą do arkusza WebView.
- `test/family-build.test.mjs` czyta teraz też podkatalogi Kotlina (wcześniej padał na `ui/`).
- Lockfile Gradle wygenerowany w CI (`--write-locks`), bo z sesji Claude nie ma dostępu do Google Maven.
- Czego nie zrobiono: mapa, karta osoby, czat i historia dalej w WebView. Brak zrzutów ekranu z telefonu (nie mam emulatora); do sprawdzenia na telefonie: Krąg, Ustawienia, przełączniki, motyw, powrót.
- Testy przed zmianą: 1330, 1296 zaliczone, 0 błędów, 34 pominięte. Po zmianie: 1332, 1298 zaliczone, 0 błędów, 34 pominięte. Android CI (assembleRelease, lint, testy JVM) zielone.
- Następny krok: R2-1 aktualizacja z ustawień, R2-3 historia 30 dni, potem mapa w Compose.

## 2026-12-23, Claude, R2-4: warstwa silnika pod interfejs Compose

- Decyzja właściciela (2026-12-23): Compose z silnikiem JS w tle; logika, klucze i protokół zostają w JS. Właściciel: „Nie czekamy na żadne recenzje, działaj Sam”, więc PR-y do `wydanie/2.0` scalam bez [Forge]; do `main` dopiero gotowe 2.0, po pytaniu do właściciela.
- Zrobiono: `starling/app/js/engine.js` (czyste funkcje): `buildSnapshot` buduje prosty stan dla ekranów natywnych (krąg, osoby, pozycje, bateria, status, miejsce, nieprzeczytane, wybrane ustawienia), bez kluczy, linków, adresu relaya i treści czatu. `runCommand` przyjmuje tylko nazwane polecenia (`share.toggle`, `sos.fire`, `sos.cancel`, `checkin`, `member.focus`, `chat.open`, `settings.set`, `settings.open`) i sprawdza argumenty (id 32 hex, lista dozwolonych ustawień z wartościami). `main.js`: `engineSnapshot()`, wysyłka do opakowania po `render()` (najwyżej 4 razy na sekundę, tylko po zmianie) przez `StarlingNative.onEngineState`, `globalThis.__bliskoEngine` z `snapshot()` i `command()`. Android: `Engine.kt` trzyma ostatni stan i słuchaczy, `Engine.command()` woła stronę przez `PageHost.eval` z `JSONObject.quote`. `StarlingBridge.onEngineState`. `sw.js` v67 z `/js/engine.js`.
- Czego nie zrobiono: żadnego ekranu Compose (następny krok R2-2/R2-5). Kotlin nie kompilowany lokalnie (brak Android SDK), sprawdzi CI.
- Testy przed zmianą: 1324, 1290 zaliczone, 0 błędów, 34 pominięte. Po zmianie: 1330, 1296 zaliczone, 0 błędów, 34 pominięte (nowy `test/engine.test.mjs`, 6 testów). `check-clean.sh` i `check-notification-privacy.sh` czyste. Na telefonie nic się nie zmienia w wyglądzie.
- Następny krok: R2-5 powłoka Compose (zależności Compose, MainActivity z ekranem ustawień R2-2 w Compose, reszta w WebView).

## 2026-12-23, Claude, R2-0: porządki po Starlingu (gałąź `wydanie/2.0`)

- Zrobiono: usunięto pliki niepotrzebne Blisko: `starling/fastlane/` (opisy sklepów), `starling/docs/fdroid/`, `starling/docs/play-listing.md`, wdrożenie Cloudflare (`relay/deploy.sh`, `relay/wrangler.toml`, skrypt `deploy` w `package.json`), nieaktywne CI i szablony upstreamu (`starling/.github/`), `CONTRIBUTING.md` i `SECURITY.md` upstreamu. `starling/README.md` (419 linii po angielsku) zastąpiony krótkim polskim opisem z wzmianką, że Blisko bazuje na Starlingu (GPL-3.0-or-later). `LICENSE`, `CHANGELOG.md` i noty w plikach zostają. `relay/d1sqlite.mjs` zostaje, bo używa go `relay/server.mjs` na CT8.
- Nowa faza R2 w `docs/PLAN.md`; D5 w „poza zakresem” poprawione (wykrywanie wypadków jest teraz w zakresie, R2-6).
- Czego nie zrobiono: Tor, kod pod przymusem, Panic, krąg demo, strona startowa w przeglądarce i katalogi de/es/fr/pt czekają na odpowiedź właściciela (pytania w dokumencie przeglądu).
- Testy przed zmianą: 1324, 1290 zaliczone, 0 błędów, 34 pominięte. Po zmianie: 1324, 1290 zaliczone, 0 błędów, 34 pominięte. `check-clean.sh` czysty. Zmiana nie dotyka kodu aplikacji, więc na telefonie nic się nie zmienia.
- CI: `test (22)` padał na 6 testach `qr.test.mjs` (automatyczny wybór maski). Przyczyna: CI instaluje najnowszy `qrcode` z PyPI, a wersja 8.3.1 wybiera maskę inaczej niż 8.2. Lokalnie: z 8.2 36/36, z 8.3.1 30/36. Nie jest to błąd naszego `qr.js`; przypięto `qrcode==8.2` w `.github/workflows/aplikacja.yml`. Bez tego padłby też `main`.
- Następny krok: R2-2 nowy układ ustawień, R2-1 aktualizacja z ustawień po wyborze źródła.

## 2026-12-09, Gemini, F5-25 / F5-4 / F5-1: wydanie 0.22.0, automatyczny `app-version.json` w CI, instrukcja dla rodziny i audyt bezpieczeństwa

- Zrobiono:
  - Podbicie wersji aplikacji do `0.22.0` (`versionCode = 2200 * 10000 + familyBuild`) w `starling/package.json`, `starling/package-lock.json`, `starling/app/js/version.js` i `starling/android/app/build.gradle.kts`.
  - `.github/workflows/aplikacja.yml`: podczas podpisywania APK w CI automatycznie generowany jest plik `app-version.json` (`versionCode`, `versionName`, `apkUrl`) i dołączany zarówno do artefaktu `kidslocation-signed`, jak i do GitHub Release.
  - `docs/INSTRUKCJA-RODZINY.md` (`F5-4`): zwięzła, 1-stronicowa instrukcja dla członków rodziny (instalacja, QR, ustawienia Xiaomi/Realme/Samsung/Huawei/Vivo, czat 1-na-1, cisza nocna, procedura po zgubieniu telefonu).
  - `docs/AUDYT-BEZPIECZENSTWA.md` (`F5-1`): pełne sprawdzenie checklisty bezpieczeństwa i prywatności dla PR-ów #41–#45.
- Co sprawdzono:
  - `starling/`: `node --test test/version.test.mjs test/approach-and-map-guards.test.mjs test/oem-readiness.test.mjs test/family-build.test.mjs` + `bash tools/check-clean.sh` + `bash tools/check-notification-privacy.sh`.
  - Wszystkie 4 poprzednie PR-y (#41–#44) zaliczyły pełne CI w GitHub Actions (`test (22)`, `test (24)`, `clean`, `android`).
- Następny krok: scalenie PR-ów `#41 -> #42 -> #43 -> #44 -> #45` na `main` (za zgodą właściciela) i publikacja podpisanego APK `0.22.0` przez GitHub Actions.

## 2026-12-09, Gemini, F2-12: nowoczesny redesign UI/UX, okrąg dokładności GPS, kolorowanie trasy i cisza nocna

- Zrobiono:
  - Nowoczesna estetyka i głębia w obu motywach (`tokens.css`, `app.css`, `chat.css`):
    - Dodano tokeny `--surface-glass` i `--shadow-card` oraz odświeżono warstwowe cienie w motywie jasnym i ciemnym przy zachowaniu kontrastu WCAG 4,5:1, celów dotyku ≥ 48 dp i `prefers-reduced-motion`.
    - Pływające elementy nad mapą (pigułka kręgu, przyciski FAB, banery, przycisk powrotu na karcie osoby, etykiety znaczników i dolna nawigacja) otrzymały półprzezroczyste matowe tło (`backdrop-filter: blur`) i responsywną reakcję dotykową.
    - Karty osób i dymki czatu zyskały subtelne obramowanie, cień oraz czytelniejszą plakietkę niskiej baterii (`.bat-low`).
  - Okrąg dokładności GPS i kolorowanie trasy wg prędkości (`map.js`, `main.js`):
    - `setAccuracyRing` / `clearAccuracyRing`: rysuje półprzezroczysty okrąg `.accuracy-ring` wokół skupionej osoby (dla odczytów `15 m < acc <= 2000 m`), czyszczony przy odznaczeniu osoby.
    - `trailSegmentColor` i ulepszone `setTrail`: koloruje segmenty trasy wg szacowanej prędkości (pieszo/postój w kolorze osoby, rower/komunikacja na bursztynowo, jazda autem na niebiesko) z płynnym zanikaniem starszych punktów.
  - Karta osoby (`ui.js`, `main.js`):
    - Etykieta jakości sygnału na chipie `.fc-acc`: `GPS, {dist}` (zielony chip `.fc-chip-good` dla `acc <= 25 m`), `Dokładność {dist}` (`25–80 m`) oraz `Przybliżona, {dist}` (chip ostrzegawczy `.fc-chip-warn` dla `acc > 80 m`).
    - Natywny link nawigacji `geo:lat,lon?q=lat,lon(imię)` w opakowaniu Android (otwiera zainstalowaną aplikację mapową na telefonie), przy zachowaniu adresu OpenStreetMap na webie / iOS.
  - Cisza nocna z bezwzględnym wyjątkiem dla SOS (`fmt.js`, `ui.js`, `main.js`):
    - Nowy przełącznik w Ustawieniach -> Powiadomienia: „Cisza nocna (22:00-07:00)” (`quietHours`).
    - Wycisza w nocy rutynowe powiadomienia o miejscach, baterii i czacie; alarmy `kind === "sos"` przechodzą **zawsze**.
  - Poprawiono pozostały napis „Starling” na „Blisko” na ekranie awaryjnym `#screen-oldweb` w `index.html`.
  - Tłumaczenia w `strings-pl/de/es/fr/pt.js`, podbity service worker do `starling-v66`, nowy test `starling/test/modern-ui-and-quiet-hours.test.mjs`.
- Czego nie zrobiono / nie sprawdzono:
  - Wizualnego odbioru na ekranie prawdziwego telefonu z Androidem w obu motywach oraz działania intencji `geo:` z OsmAnd/Google Maps (do sprawdzenia po zbudowaniu APK).
- Co sprawdzono:
  - Pełny zestaw testów w `starling/`: `node --test test/*.test.mjs` -> **1324 testy, 1290 zaliczonych, 0 błędów, 34 pominięte**.
  - `bash tools/check-clean.sh` i `bash tools/check-notification-privacy.sh` -> czysto.
  - Zweryfikowano `git diff --name-only main` na plikach zamrożonych (`crypto.js`, `wire.js`, `PROTOCOL.md`, `relay/`) -> 0 zmian.
- Następny krok: recenzja i scalenie po kolei PR-ów #41 -> #42 -> #43 -> #44, następnie budowa APK w CI i test na telefonach rodziny.

## 2026-12-09, Gemini, F3-10: prywatny czat 1-na-1 E2E (ECDH + AES-256-GCM, ADR-003)

- Zrobiono:
  - `docs/adr/ADR-003-czat-prywatny.md`: opisano format `t: "dm"` (`{v, ts, t:"dm", to, k, q, ct}`), wyprowadzanie klucza parą P-256 ECDH + HKDF-SHA-256 + AES-256-GCM z kontekstem `(from, to, k, q)`, limity (`DM_SOFT_CHARS = 220`, budżet bajtów mieszczący się w `PAD_LEN - PAD_RESERVE = 488 B`) i zasady bezpieczeństwa. Żaden z plików zamrożonych (`crypto.js`, `wire.js`, `PROTOCOL.md`, relay) nie został zmieniony.
  - `starling/app/js/dm.js`: czysty moduł WebCrypto (`dmMeasure`, `sealDm`, `readDmShape`, `openDm`). Pozostali członkowie kręgu widzą jedynie standardową kopertę 512 B z nieczytelnym `ct`; relay nie odróżnia wiadomości prywatnej od pozycji ani czatu grupowego.
  - `starling/app/js/net.js`: dodano obsługę `obj.t === "dm"` obok `"chat"` i `"place"` (`onDm`), z tą samą deduplikacją i regułą `backlogFloor`, bez naruszania stanu pozycji/SOS.
  - `starling/app/js/chat.js`: obsługa wątków per odbiorca (`peer`, `dmQ`, `reads`, `dmPeers`), izolacja wiadomości kręgu i wątków 1-na-1, oddzielne liczniki nieprzeczytanych per wątek + suma dla plakietki zakładki, zachowanie `peer` przy `retry`, zapis/odczyt w szyfrowanym archiwum i czyszczenie przy blokadzie / panic wipe.
  - `starling/app/js/chatview.js` i `starling/app/css/chat.css`: poziomy pasek przełączania rozmów (`.cht-threads`: **Wszyscy** + pigułki per członek z awatarem i plakietką nieprzeczytanych, cele dotyku 48 dp), nagłówek z kłódką „Rozmowa prywatna, tylko między wami”, osobny licznik 220 znaków/bajtów dla DM i opis szyfrowania 1-na-1 w panelu informacji.
  - `starling/app/js/main.js`: podpięcie `sealDm`/`openDm` na przypiętych kluczach `epk`, otwieranie prywatnej rozmowy bezpośrednio przyciskiem **Napisz** na karcie osoby (`openChatWith`), reset aktywnego wątku przy zmianie kręgu / blokadzie / panic wipe. Powiadomienia na ekranie blokady zachowują pełną politykę prywatności (`chatNotice` + `notifyDetail`).
  - Tłumaczenia w `strings-pl/de/es/fr/pt.js`, precache `/js/dm.js` i `starling-v65` w `sw.js`, nowy test `starling/test/dm-chat.test.mjs`.
- Czego nie zrobiono / nie sprawdzono:
  - Test E2E w prawdziwej przeglądarce z dwoma telefonami w jednym kręgu (do sprawdzenia po wdrożeniu APK).
- Co sprawdzono:
  - W `starling/`: `node --test test/dm-chat.test.mjs test/chat.test.mjs test/chat-view.test.mjs test/chat-net.test.mjs test/chat-app.test.mjs test/chat-relay.test.mjs test/i18n.test.mjs test/sw-manifest.test.mjs test/notify-kinds.test.mjs test/redesign-nav.test.mjs` -> 138/138 zaliczonych, 0 błędów.
  - `bash tools/check-clean.sh` i `bash tools/check-notification-privacy.sh` -> czysto.
- Następny krok: F2-12 (nowoczesny redesign UI/UX, okrąg dokładności GPS, etykieta jakości sygnału, kolorowanie trasy wg aktywności, cisza nocna z wyjątkiem SOS).

## 2026-12-09, Gemini, F5-24: ochrona wielu marek OEM, kreator gotowości, QR i aktualizacje z własnego serwera

- Zrobiono:
  - Wielomarkowe wykrywanie zamykania aplikacji w tle (`SystemKill.kt`, `StarlingBridge.kt`, `sharehealth.js`):
    - Rozpoznawanie marek `xiaomi` (Xiaomi/Redmi/POCO), `realme` (Realme/OPPO/OnePlus), `samsung`, `huawei` (Huawei/Honor), `vivo` (Vivo/iQOO) i `other`.
    - Wykrywanie procesów czyszczących innych producentów (`OemCleaner`: athena/oplus/coloros/quickfreeze/mars/freecess/smartmanager/powergenie) oraz zamrożenia przez OS (`SystemFreeze`: `REASON_LOW_MEMORY`/`EXCESSIVE_RESOURCE_USAGE`/`FREEZER`), bez przechwytywania ręcznego Force Stop.
    - Dedykowane skróty ustawień autostartu i baterii w `SystemKill.openHelp` (z bezpiecznym fallbackiem do ustawień aplikacji) oraz poradniki per marka w `openKillHelpSheet`.
  - Kreator gotowości telefonu (`openReadinessSheet` w `ui.js`, podpięty w zakładce **Krąg** jako „Gotowość telefonu”): pokazuje na żywo status Lokalizacji w tle, Oszczędzania baterii oraz Ustawień producenta z przyciskami naprawczymi.
  - Samodzielne sprawdzanie aktualizacji APK wyłącznie z własnego serwera rodziny (`GET <relay>/app-version.json` z walidacją tego samego originu, zero zapytań do GitHuba/sklepów); opis w `docs/PODPIS-APK.md`.
  - Łatwiejsze dołączanie rodziny: przycisk **Skanuj kod** przeniesiony na górę okna dołączania w `promptPasteInvite` jako główna akcja.
  - Tłumaczenia w `strings-pl/de/es/fr/pt.js`, style `.ready-*` w `app.css`, nowy test `test/oem-readiness.test.mjs`, service worker `starling-v64`.
- Czego nie zrobiono / nie sprawdzono:
  - Kompilacja Kotlina i intenty na prawdziwych telefonach Realme/Samsung/Huawei/Vivo (brak Android SDK w VM; kompilację sprawdzi CI).
- Co sprawdzono:
  - W `starling/`: `node --test test/oem-readiness.test.mjs test/system-kill.test.mjs test/i18n.test.mjs test/sharehealth.test.mjs test/redesign-nav.test.mjs test/sw-manifest.test.mjs test/family-build.test.mjs` -> 111/111 zaliczonych, 0 błędów.
  - `bash tools/check-clean.sh` i `bash tools/check-notification-privacy.sh` -> czysto.
- Następny krok: F3-10 (ADR-003 i prywatny czat 1-na-1 E2E na kluczach ECDH).

## 2026-12-09, Gemini, F5-23: geofencing odporny na nadajniki, zbliżanie do domu, poprawki błędów i D8

- Zrobiono:
  - Eliminacja fałszywych alertów „opuszcza dom / szkołę” przy przełączaniu nadajników:
    - `starling/app/js/places.js`: punkty o dokładności gorszej niż `LEAVE_MAX_ACC_M` (80 m) nie mogą już wywołać `leave`; punkty z zakresu `25–80 m` wymagają potwierdzenia drugim kolejnym odczytem poza strefą po co najmniej `LEAVE_CONFIRM_MS` (25 s); przy ocenie wyjścia wliczane jest pełniejsze `acc` (`leaveConf` do 80 m).
    - `starling/app/js/fixgate.js`: w trybie `still` skok z sieci/nadajnika (`acc > 25 m`) nie nadpisuje już kotwicy w budynku nawet w ramach mnożnika `1.5x`; czysty punkt `network` nie odciąga ostrego punktu GPS w oknie `HOLD_MS`.
    - `starling/android/app/src/main/kotlin/app/starlingmap/StillClock.kt` + `LocationService.kt`: przekazywanie nazwy dostawcy (`prov`) do `geo.js`; pojedynczy skok z nadajnika bez ruchu z sensora `SIGNIFICANT_MOTION` nie wyprowadza telefonu z trybu `still`. Test JVM w `StillTest.kt`.
  - Bliższa lokalizacja przy zbliżaniu się do domu:
    - Dodano promień miejsca `50 m` (`PLACE_RADII = [50, 100, 250, 500]`).
    - Strefa podejścia `nearAnyPlace` (do `radius + 450 m`): w `main.js` + `StarlingBridge.setApproachMode` + `LocationService.setApproachMode` telefon w ruchu w pobliżu zapisanego miejsca czasowo przełącza GPS na wysoką dokładność (`LocationPlan.FLOOR_MS`) i wysyła po przesunięciu co 10 m zamiast 25 m.
    - Powiadomienie „{who} zbliża się do: {place}” (`places.js` + `main.js` + tłumaczenia pl/de/es/fr/pt, z cooldownem 15 min).
  - Poprawki błędów i D8:
    - `starling/app/js/map.js` i `main.js`: twarda walidacja `Number.isFinite(lat) && Number.isFinite(lon)` oraz ochrona przed `undefined` z `map.getZoom()` w `focusOn` (eliminuje `Invalid LatLng (NaN, NaN)`).
    - `MainActivity.kt`: kolory pasków systemowych zsynchronizowane z `tokens.css` (`#F1F4F2` / `#12141C`).
    - `build.gradle.kts` i `docs/DECYZJE.md`: zamknięto D8 przez rozszerzenie mnożnika `versionCode` do `2100 * 10000 + familyBuild`.
    - Service worker podbity do `starling-v63`.
- Czego nie zrobiono / nie sprawdzono:
  - Kotlin nie kompilowany lokalnie (brak Android SDK w VM), zweryfikuje CI. Nie sprawdzono jeszcze na prawdziwym telefonie w terenie.
- Co sprawdzono:
  - W `starling/`: `node --test test/*.test.mjs` -> 1309 testów, 1275 zaliczonych, 0 błędów, 34 pominięte.
  - `bash tools/check-clean.sh` -> czysto; `bash tools/check-notification-privacy.sh` -> czysto.
- Następny krok: F5-24 (ochrona przed ubijaniem dla wielu marek OEM, kreator gotowości, łatwiejsze dodawanie rodziny i aktualizacje z własnego serwera).

## 2026-10-25, F5-22b: poprawki P2 po recenzji PR #39

- Nagłówek F5-22 bez nazwy modelu.
- `StarlingApp.appScope` (`SupervisorJob` + `Dispatchers.IO`) zamiast jednorazowego `CoroutineScope(Dispatchers.IO)`.
- `notif_killed_title`, `notif_killed_text` i `notif_resume_sticky_text` przetłumaczone na de/es/fr/pt (wcześniej angielskie kopie). Test w `test/system-kill.test.mjs`.
- Testy przed zmianą: 1298, 1264 zaliczone, 0 błędów, 34 pominięte. Po zmianie: 1299, 1265 zaliczone, 0 błędów, 34 pominięte. `check-clean.sh` czysty. Nie sprawdzone na telefonie.

## 2026-10-25, F5-22: Xiaomi zamyka Blisko, udostępnianie wraca samo

- Zgłoszenie: Xiaomi 22111317PG (Android 14, HyperOS), raport: „FORCE STOP stop app.kidslocation due to LockScreenClean” (REASON_USER_REQUESTED), wcześniej „SwipeUpClean”. Mimo Autostartu, „Bez ograniczeń”, lokalizacji „Zawsze” i wszystkich przełączników w aplikacji.
- POCO X5 5G (najnowszy HyperOS) nie ma kłódki w ostatnich aplikacjach, więc nic na niej nie polega.
- Ważne ograniczenie: wymuszone zatrzymanie kasuje alarmy i zadania, a Android nie budzi zatrzymanej aplikacji (bez boot, bez alarmu) do czasu, aż ktoś ją otworzy. Wykrycie i wznowienie działają więc przy następnym starcie procesu, w praktyce przy otwarciu. Pozostali widzą w tym czasie „Brak sygnału”.
- 1: `SystemKill.kt` + `StarlingApp` (manifest): przy każdym starcie procesu czyta `ApplicationExitInfo`; powód 10 lub 13 z LockScreenClean/SwipeUpClean/OneKeyClean przy włączonym udostępnianiu (bez nowszego Stop od osoby) to nie zatrzymanie przez człowieka. Powiadomienie „Telefon zamknął Blisko”, wznowienie (`ShareResume.onKilled`), w raporcie „Zabite przez system Xiaomi: <powód>, <czas>, przerwa <min>”.
- 2: brak pozycji od innej osoby przez ponad 20 min (`SILENT_MS`): na liście „Brak sygnału od N min”, jedno powiadomienie na przerwę. Bez zmian w protokole.
- 3 i 8: alert „Telefon zamknął Blisko” u zabitej osoby i ekran „Jak temu zapobiec” (Autostart, bateria, ustawienia aplikacji, kłódka „jeśli telefon ją ma”); na Xiaomi otwiera się sam po wykryciu. Każdy przycisk z zapasowym ekranem ustawień aplikacji.
- 4: nowa instalacja: „Udostępniaj po zamknięciu”, wznawianie po restarcie i po aktualizacji domyślnie włączone. Istniejąca instalacja (aktualizacja) zachowuje stan: `ShareResume.settleDefaults` raz zapisuje „wyłączone” dla przełącznika, którego nikt nie ruszał (recenzja [Forge] P1-2). Nowa instalacja rozpoznawana po `firstInstallTime == lastUpdateTime`. Wartość zapisana przez osobę zostaje zawsze (`ShareResume.settled`, testy JVM w `SettleDefaultsTest.kt`: świeża instalacja, aktualizacja bez wartości, aktualizacja z zapisaną wartością). Alarm i wykrycie wznawiają przy dowolnym z dwóch przełączników.
- 5: brak uprawnienia w chwili wznowienia nie czyści już przełączników; wznowienie jest pomijane, a powód trafia do raportu („Last resume skipped”).
- 6: blokada aplikacji nie blokuje włączenia wznawiania (opis mówi, że klucz zostaje zamknięty do odblokowania).
- 7: `LocationService` zwraca `START_STICKY` dla działającego udostępniania; restart bez intencji idzie przez `ShareResume.onSticky`. W praktyce na Androidzie 12-14 start usługi z tła jest odrzucany (`ForegroundServiceStartNotAllowedException`), więc STICKY zwykle daje tylko powiadomienie „Dotknij, aby wznowić udostępnianie.” (`notif_resume_sticky_text`) i wpis w raporcie, a nie wznowienie (recenzja P2-1).
- Odczyt `ApplicationExitInfo` idzie na `Dispatchers.IO` (P2-3; kotlinx-coroutines jest już w buildzie przez androidx lifecycle, bez nowej zależności). Linia „Zabite przez system Xiaomi” w raporcie jest po polsku, bo tak brzmiała specyfikacja, reszta raportu po angielsku (P2-4).
- 9: raport: odmowy startu usługi w tle (`ForegroundServiceStartNotAllowedException`) i `isIgnoringBatteryOptimizations`.
- Testy JVM (`testDebugUnitTest`) uruchamia CI, lokalnie brak Android SDK. Testy przed zmianą: 1289, 1255 zaliczone, 0 błędów, 34 pominięte. Po zmianie: 1298, 1264 zaliczone, 0 błędów, 34 pominięte (nowy `test/system-kill.test.mjs`, poprawione testy starego zachowania). `check-clean.sh` czysty. Service worker v62.
- Nie sprawdzone na telefonie. Kotlin nie kompilowany lokalnie (brak Android SDK w sesji), kompiluje CI.
- Następny krok: na Xiaomi włączyć udostępnianie, zablokować ekran, poczekać na LockScreenClean, otworzyć Blisko i sprawdzić raport.

## 2026-10-24, Claude, F5-21: mapa pusta po otwarciu, prostsze ustawienia, pytanie przed Stop

- Zgłoszenie 2026-10-24: po otwarciu aplikacji, która długo działała w tle, mapa była pusta; wymuszenie zatrzymania pomagało.
- Przyczyna (z kodu): poller nie miał limitu czasu. Zapytanie, które zawisło (połączenie zerwane, gdy strona była zamrożona), trzymało `inFlight` na zawsze i każde kolejne pobranie od razu się kończyło; wysyłanie działało, bo nadawca ma swój limit 20 s.
- `net.js`: zapytanie do relaya przerywane po 25 s; zaległe zapytanie jest porzucane i idzie nowe. Porzucana jest tylko część sieciowa, nigdy odczyt zaległości, żeby wiadomość kontrolna nie została obsłużona dwa razy (test).
- Ustawienia: klucze, blokada aplikacji, relay i Tor, eksport i strefa niebezpieczna schowane pod „Pokaż ustawienia zaawansowane”; skróty z ekranu kręgu rozwijają je same. Osoby i klucze: lista osób na górze, numery bezpieczeństwa pod „Pokaż numery bezpieczeństwa”.
- Wyłączenie udostępniania pyta „Wyłączyć udostępnianie?” (w trybie dziecka zamiast tego PIN).
- Tekst o relayu: „usuwa je najpóźniej po tygodniu” (pl; inne języki mają stare tłumaczenie).
- Sprawdzone: testy jednostkowe 1255/0, `e2e_child_mode.mjs` 2 z 3 uruchomień zielone; raz pojawił się błąd mapy „Invalid LatLng (NaN, NaN)”, przyczyna nieustalona, na main 1 uruchomienie zielone. Do zbadania.
- Service worker v61.

## 2026-10-23, Claude, F5-20: relay trzyma dane 7 dni

- Właściciel 2026-10-23: telefon po awarii ma sam dociągać nowe klucze, bez zakładania kręgu od nowa.
- Ustalone z kodu: telefon po wybudzeniu czyta zaległości z relaya, zanim usunie stare klucze (`holdTrimForBacklog`), a zapadka dogania do 30 dni (`MAX_CATCHUP_EPOCHS`). Jedynym ograniczeniem było sprzątanie relaya po 24 h.
- `relay/src/index.js`: `retentionMs(env)` (TTL_MS, chyba że `RETENTION_MS` dłuższe, maks. 30 dni). `relay/server.mjs` domyślnie 7 dni. Cloudflare bez zmiennej zostaje przy 24 h. `wire.js` nietknięty.
- Właściciel musi uruchomić `aktualizuj-relay.sh` na CT8.
- Nie zrobiono: automatyczne ponowne przyjęcie telefonu wyłączonego dłużej niż retencja (nowy typ wiadomości w protokole, osobna decyzja).
- Sprawdzone: testy jednostkowe (nowy `test/relay-retention.test.mjs`), `check-clean.sh`.

## 2026-10-23, Claude, F5-19: krąg nie rozjeżdża się po uśpieniu telefonu

- Zgłoszenie 2026-10-23: telefon córki po dobie bez procesu (OneKeyClean, mało pamięci) wysyła pozycje, ale nikogo nie widzi; telefon właściciela działa.
- Przyczyna (z kodu): codzienna zmiana kluczy. Telefon, który przespał cudzą zmianę, budzi się ze swoim licznikiem już po terminie i robi własną zmianę na starym kanale. Pozostali dawno z niego wyszli, więc krąg rozpada się na dwa. Gdy uśpienie trwa ponad dobę, opakowanie klucza wygasa na relayu (TTL 24 h w `wire.js`, zamrożony) i telefon nie ma jak dogonić kręgu.
- Zmiana: dzienna zmiana kluczy tylko wtedy, gdy telefon od wybudzenia odebrał poprawną odpowiedź relaya i widział w ostatniej godzinie wpis innego członka na tej generacji. Telefon, który nikogo nie widzi, nie zmienia kluczy, tylko czeka na cudzą zmianę z relaya.
- Nowe ostrzeżenie: gdy generacja ma ponad dobę, odczyt działa od 30 minut, a nikt inny nic nie wysłał przez 30 minut, mapa mówi, że telefon mógł przegapić klucze, i radzi nowe zaproszenie.
- Nie zrobiono: automatyczny powrót telefonu uśpionego dłużej niż TTL; wymagałby trzymania starych kluczy albo zmiany protokołu.
- Sprawdzone: testy jednostkowe (nowy `test/rekey-liveness-source.test.mjs`), `check-clean.sh`. Service worker v60. Nie sprawdzone na dwóch telefonach.

## 2026-10-19, Claude, F5-18: tryb dziecka chowa ustawienia i krąg

- Zgłoszenie właściciela 2026-10-19: córka sama zmienia ustawienia i wypada z kręgu; raport z 17:07Z pokazuje udostępnianie wyłączone bez zapisanego powodu.
- W trybie dziecka PIN rodzica jest teraz potrzebny przed: ustawieniami (klucze, relay, Tor, blokada, wymazanie, opuszczenie kręgu, eksport), listą kręgów (przełączanie), osobami i kluczami (usuwanie, ponowne klucze), nowym kręgiem, dołączaniem przez wklejony link i otwarciem linku zaproszenia, gdy telefon jest już w kręgu.
- Dobry PIN otwiera te ekrany na 60 s; wyjście z aplikacji zamyka je od razu.
- Raport udostępniania ma linię „Child mode: yes/no”.
- Sprawdzone: testy jednostkowe (nowy `test/child-mode-guards-source.test.mjs`), `test/e2e_child_mode.mjs` z nowymi krokami dla ustawień, `check-clean.sh`. Service worker v59.
- Nie sprawdzone na telefonie. Bez administratora urządzenia córka nadal może wyłączyć lokalizację w Androidzie lub wyczyścić dane aplikacji.

## 2026-10-18, Claude, F5-16: Blisko jako administrator urządzenia

- Zgoda właściciela 2026-10-18 (karta decyzji „Tak, rób”).
- `ChildLock.kt` + `AdminReceiver`: gdy Blisko jest device owner, włączenie trybu dziecka nakłada ograniczenia (lokalizacja, zarządzanie aplikacjami, tryb awaryjny, reset fabryczny, tryb samolotowy), blokuje odinstalowanie i przyznaje na stałe zgody na lokalizację i powiadomienia; wyłączenie trybu zdejmuje je. „Usuń administratora urządzenia” wymaga PIN-u i woła `clearDeviceOwnerApp`.
- Ustawienie przez `adb shell dpm set-device-owner app.kidslocation/app.starlingmap.AdminReceiver`, opis w `docs/OCHRONA-TELEFONU-DZIECKA.md`.
- Nie sprawdzone na telefonie: zachowanie HyperOS przy ograniczeniach (kafelek lokalizacji, kafelek trybu samolotowego) i czy przyznanie zgody na lokalizację w tle przez device owner przechodzi na Androidzie 14.

## 2026-10-18, Claude, F5-15: drugi budzik wznawiania

- Córka (Poco) znowu znikała mimo wznawiania. Obok alarmu co 15 minut jest teraz zadanie okresowe JobScheduler (`ShareJob`, 15 minut, przetrwa restart), które woła ten sam `ShareResume.onWatchdog`, więc wznowienie nie odpali się dwa razy.
- Czeka: raport udostępniania z telefonu córki po kolejnym zniknięciu. Tryb administratora urządzenia (blokada lokalizacji i wymuszenia zatrzymania) czeka na wyraźną zgodę właściciela.

## 2026-10-18, Claude, F5-3, F5-4, F5-5, F3-8: kopia relaya, instrukcja, upstream, protokół

- Zgoda właściciela 2026-10-18 („Rób wszystko, masz moje zgody”) obejmuje dopisek w `PROTOCOL.md`.
- `starling/tools/kopia-relay.sh`: dzienna kopia bazy relaya przez `VACUUM INTO`, 7 ostatnich, instalacja do crona jednym poleceniem (`docs/WDROZENIE-CT8.md`). Sprawdzone lokalnie na Node 22; na CT8 do uruchomienia przez właściciela.
- `docs/INSTRUKCJA-RODZINY.md`: instalacja, ustawienia baterii, dołączanie, codzienne użycie, zgubiony telefon.
- `docs/AKTUALIZACJE-UPSTREAM.md`: raz w miesiącu i od razu przy poprawkach bezpieczeństwa, przez `git subtree pull` na gałęzi zadania.
- `starling/docs/PROTOCOL.md`: sekcja „Chat and place messages” (bez zmian w kryptografii i formacie ramki), odnośniki do `CHAT.md` i `PLACES.md`.
- Nie zrobiono: F5-1 przegląd innym modelem (Gemini niepodpięty).

## 2026-10-18, Claude, F5-14: tryb dziecka

- Prośba właściciela: córka (9 lat) nie może przypadkiem wyłączyć udostępniania.
- Ustawienia, Udostępnianie, „Tryb dziecka”: PIN rodzica (4 do 8 cyfr, PBKDF2 w `app/js/shareguard.js`, w bazie tylko sól i skrót). Wyłączenie udostępniania, wyjście z kręgu i wyłączenie trybu wymagają PIN-u. Po trzech błędach rośnie czas oczekiwania (od 30 s do 15 min).
- Android: przy włączonym trybie z powiadomienia znika „Zatrzymaj”, a już wysłane polecenie Stop jest ignorowane (`PageHost.shareGuard`). Przełączniki „Udostępniaj po zamknięciu aplikacji” i wznawiania po restarcie są zablokowane, gdy są włączone.
- Uczciwie w opisie: ustawienia Androida nadal pozwalają wyłączyć lokalizację albo wymusić zatrzymanie; krąg widzi wtedy wiek ostatniej pozycji. Zapomniany PIN: wyczyszczenie aplikacji i ponowne dołączenie.
- Testy: `test/shareguard.test.mjs`, nowy test źródła powiadomienia, `test/e2e_child_mode.mjs` (ręcznie, przechodzi lokalnie).

## 2026-10-18, Claude, F6-8: miejsca od razu dla nowych osób, test e2e

- `test/e2e_shared_places.mjs` (Playwright, dwa telefony, uruchamiany ręcznie): A dodaje miejsce, B je dostaje, B zmienia nazwę i promień, A to dostaje, A usuwa, B traci; feed relaya nie zawiera nazwy. Przechodzi lokalnie.
- Nowa osoba w kręgu dostaje miejsca od razu: gdy roster urośnie albo kanał się zmieni (przyjęcie nowej osoby zmienia klucze), telefon wysyła swoje miejsca poza sześciogodzinnym rytmem.

## 2026-10-18, Claude, F5-13: powiadomienia mówią, kto i co

- Prośba właściciela: treść czatu i konkretne zdarzenia w powiadomieniach zamiast „Otwórz Blisko, żeby zobaczyć, co się stało”.
- Domyślnie włączone: szczegóły zdarzeń, także na zablokowanym ekranie, oraz nadawca i treść wiadomości czatu. Telefony z zapisanymi starymi ustawieniami dostają to raz (`wordyDefault`); każdą opcję można wyłączyć w ustawieniach.
- Przy włączonych szczegółach przez `notifyDetail` idą wszystkie zdarzenia kręgu: miejsca, bateria, check-in, prośby, SOS (SOS zostaje na kanale alarmowym z dzwonkiem). Dotknięcie otwiera tę osobę.
- `tools/check-notification-privacy.sh` dalej przechodzi: bez zgody na zablokowany ekran nic z treści nie trafia do powiadomienia.

## 2026-10-18, Claude, F2-11: metry w polskiej aplikacji, raport jako Blisko

- Jednostki „Automatycznie” idą za językiem aplikacji: polska aplikacja pokazuje metry i kilometry, nawet gdy telefon ma język angielski (USA). Wcześniej telefony z angielskim pokazywały stopy i mile.
- Raport udostępniania zaczyna się od „Blisko sharing report”. „Okolica, około 1 km” nie łamie się przed „km”. Linia „Wspólne / Tylko na tym telefonie” na liście miejsc ma styl drugiej linii.
- Zrzuty przy szerokości 360 px: mapa, lista, karta osoby, Miejsca, Czat, Krąg bez wyjść poza ekran. Czekam na zrzuty od właściciela z miejsc, gdzie układ się rozjeżdża.

## 2026-10-18, Claude, F5-12: krąg, który ucichł, czyta okno od nowa

- 2026-10-18 krąg rozjechał się po zmianie kluczy: telefon w tle nie przeszedł na nowy kanał, a po otwarciu aplikacji od razu dogonił resztę (świeża strona czyta całe okno jeszcze raz).
- Teraz robi to sam: gdy przez 20 minut nikt inny w kręgu nic nie wysłał, strona czyści roster i czyta okno relaya od początku (`poller.rewind`), najwyżej raz na 20 minut. Zgubiona wiadomość ze zmianą kluczy trafia wtedy ponownie do obsługi.
- Testy: `test/quiet-rewind.test.mjs`, cały zestaw zielony. Do sprawdzenia na telefonach przy następnej dziennej zmianie kluczy.

## 2026-10-18, Claude, F6: wspólne miejsca w kręgu

- D7 według odpowiedzi domyślnych: każdy w kręgu zmienia i usuwa; nowe miejsce jest wspólne, przełącznik „Udostępniaj w kręgu” robi z niego prywatne; stare miejsca zostają prywatne; alerty liczy każdy telefon sam.
- Wiadomość `t:"place"` w strumieniu członka (jak czat), ostatni zapis wygrywa po `(w, członek)`, znaczniki usunięcia przez 7 dni, każdy telefon co 6 h ponownie wysyła swoje zapisy. Opis: `starling/docs/PLACES.md`.
- Kod: `places.js` (format, parser, scalanie), `net.js` (kierowanie do `onPlace`), `main.js` (wysyłka, odbiór, ponowne wysyłanie), `ui.js` (przełącznik, kto ostatnio zmienił). Testy: `test/places-shared.test.mjs`, cały zestaw zielony (1257 testów, 0 błędów).
- Nie zrobione: e2e z dwoma telefonami (F6-6) i dodatek do `PROTOCOL.md` (wymaga zgody właściciela). Do sprawdzenia na telefonach.

## 2026-10-16, Claude, F5-11: śmierć strony przy czyszczeniu HyperOS nie blokuje wznowienia

- Raport z Xiaomi 2407FPN8EG (wersja 36): „SwipeUpClean” godzinę wcześniej, a ostatnie zatrzymanie zapisane jako „the page crashed”. HyperOS najpierw zabija renderer WebView, więc `onRenderProcessGone` zapisywało trasę `renderer`, a budzik uznawał ją za decyzję człowieka i nie wznawiał.
- `ShareResume.killedBySystem` traktuje teraz `renderer` i `stalled` jak `system`. Gdy strona padnie bez okna, a „udostępniaj po zamknięciu” jest włączone, budzik startuje za 60 s.
- Testy: `node --test test/share-auto-resume.test.mjs` zielone. Sprawdzić na Xiaomi i Poco po instalacji.

## 2026-10-16, Claude, F5-10: zamknięcie z listy ostatnich na Xiaomi nie kończy udostępniania

- Raport z Xiaomi (wersja 34) pokazał przyczynę: „Last share stopped by: a swipe” i wyjścia
  procesu „SwipeUpClean”. HyperOS przy zamknięciu karty w ostatnich aplikacjach zabija stronę,
  a potem cały proces. `onTaskRemoved` zapisywał to jako zatrzymanie przez osobę („swipe”),
  więc strażnik nigdy nie wznawiał udostępniania.
- Teraz przy włączonym „Udostępniaj po zamknięciu aplikacji” takie zamknięcie kończy usługę
  jako zatrzymanie przez system i ustawia strażnika na 60 s (`ShareResume.AFTER_SWIPE_MS`),
  który wznawia udostępnianie bez otwierania aplikacji. Bez tej opcji zachowanie bez zmian.
- Do sprawdzenia na telefonie: zamknąć Blisko z listy ostatnich i po około minucie zobaczyć
  powiadomienie o wznowieniu oraz świeżą pozycję u innych.

## 2026-10-15, Claude, F5-9: raport udostępniania mówi, jak zginął proces

- Zgłoszenie: udostępnianie dalej staje na Xiaomi 14T Pro i Poco X5 5G. Raport z Poco był
  zrobiony już po ponownym otwarciu aplikacji, więc nie mówił, co zakończyło poprzednie
  udostępnianie.
- Raport ma teraz „Last share stopped by” (trasa zatrzymania z `PREF_STOP_ROUTE`, o ile strona
  jej jeszcze nie odczytała) i do 4 wpisów `ApplicationExitInfo` (Android 11+): powód, wiek,
  ważność procesu i opis systemu oczyszczony do bezpiecznych znaków (na Xiaomi zwykle nazywa
  proces, który zabił aplikację).
- Następny krok: raport z telefonu po zatrzymaniu, potem poprawka w miejscu, które wskaże.

## 2026-10-15, Claude, F5-8: relay hostuje stronę pomocy SOS

- Link pomocy SOS prowadzi na `<relay>/help`, a relay odpowiadał 404. `relay/server.mjs` podaje
  teraz pliki aplikacji z folderu `app/` obok relaya (lub `STATIC_DIR`, pusty wyłącza), tylko dla
  GET i HEAD, na które API odpowiedziało 404. `/help` to `help.html`. Ścieżki są sprawdzane przez
  `realpath`, nic spoza folderu nie wychodzi. Nagłówki jak w `app/_headers`.
- Na CT8 skrypt `aktualizuj-relay.sh` (w plikach projektu) kopiuje cały `starling/` i uruchamia
  `npm ci` oraz `tools/sync-vendor.sh`, bo strona potrzebuje Leafleta.
- Testy w `test/server.test.mjs`. Nie sprawdzone na prawdziwym CT8.

## 2026-10-15, Claude, F2-10c: lista rodziny zwija się do samej nazwy kręgu

- Zgłoszenie: na widoku ogólnym lista rodziny nie daje się zwinąć. Najniższa pozycja („peek”)
  zajmowała około 40% ekranu (przyciski i rząd osób).
- Nowa najniższa pozycja arkusza `min`: widać tylko uchwyt i nazwę kręgu. Arkusz zjeżdża tam
  po dotknięciu lub przeciągnięciu mapy i po przesunięciu palcem w dół. Uchwyt wraca do „peek”.
  Ukryte przyciski i rząd osób są `inert`.
- `test/e2e_card_fold.mjs` sprawdza też arkusz. Service worker v52.

## 2026-10-15, Claude, F2-10b: karta osoby naprawdę się zwija

- Przyczyna zgłoszenia „karta się nie zwija”: `renderFocusCard` nadpisywał `className` przy każdym
  odświeżeniu (nowa pozycja, ruch mapy) i gubił `fc-min`. Teraz klasa zwinięcia zostaje.
- Karta zwija się też przesunięciem palca w dół od jej górnej części i rozwija w górę
  (zdarzenia dotyku, bo przewijanie listy anuluje zdarzenia pointer).
- Dotknięcie mapy (pointerdown na kontenerze Leafleta, poza znacznikami) zwija kartę od razu.
- Nowy test e2e `test/e2e_card_fold.mjs` (CDP, dotyk) i test źródła. Service worker v51.

## 2026-10-15, Claude, F2-10: powrót z karty osoby i zwijanie

Właściciel: z karty osoby nie da się wrócić do mapy inaczej niż przez inną zakładkę; nie da
się zwinąć karty ani arkusza kręgu, żeby zobaczyć całą mapę.

Zrobiono: systemowe „Wstecz” na Androidzie najpierw pyta stronę (`window.__starlingBack`,
`stepBack()` w `main.js`): zamyka okno, czat, kartę osoby, wraca z zakładki na mapę, zwija
arkusz; dopiero mapa w stanie początkowym oddaje „Wstecz” dotychczasowym regułom. Ponowne
dotknięcie zakładki Mapa zamyka kartę osoby. Uchwyt karty osoby jest przyciskiem: zwija kartę
do pierwszego wiersza i rozwija. Przesunięcie lub dotknięcie mapy zwija kartę osoby albo
arkusz kręgu do minimum. sw cache v50.

Sprawdzono: `npm test` 1238, 0 błędów; e2e sheet_drag i wrapper przechodzą. Nie sprawdzono
na telefonie ani zrzutem ekranu zwiniętej karty.

---

## 2026-10-15, Claude, F5-7: udostępnianie zabijane na Xiaomi i Poco

Właściciel: na Xiaomi 14T Pro i Poco X5 5G udostępnianie znika po kilku godzinach mimo
zgód „zawsze”, braku ograniczeń baterii, autostartu i zablokowania w ostatnich.

Zrobiono: alarm-strażnik (`ShareResume.armWatchdog`, co 15 min, odnawiany przy każdym ticku
usługi). Alarm przeżywa zabity proces; gdy przyjdzie, a usługa nie działa i udostępnianie
jest nadal uzbrojone, a od uzbrojenia nikt go nie zatrzymał (`killedBySystem`), idzie tą
samą ścieżką co po restarcie telefonu: przy włączonym automatycznym wznawianiu wraca samo,
w przeciwnym razie powiadomienie „Telefon zatrzymał Blisko w tle. Dotknij…”. Zatrzymanie
przez osobę kasuje alarm. Bez nowych uprawnień.

Sprawdzono: `npm test` 1237, 0 błędów (testy źródłowe Kotlina). Nie sprawdzono na telefonie;
pełne wymuszone zatrzymanie (force stop) kasuje też alarmy, więc wtedy strażnik nie pomoże.

---

## 2026-10-15, Claude, F5-6: poprawki po wydaniu 1.0

Zrobiono:

- Powiadomienia o miejscach (`detailAlerts`): bez zgody na zablokowany ekran powiadomienie
  nie zawiera imienia ani miejsca także w wersji prywatnej, tak samo jak czat (F3-9).
  Strażnik w `Events.kt` obejmuje teraz każdy rodzaj; `check-notification-privacy.sh` i
  `detail-alerts.test.mjs` sprawdzają ogólny warunek.
- Oś zdarzeń osoby: przy każdym przejeździe prędkość maksymalna („maks. 95 km/h”), liczona
  na telefonie odbiorcy z punktów trasy, które już ma. Wymaga dwóch odcinków z rzędu
  (odporność na pojedynczy zły odczyt), pokazywana od 25 km/h. Bez zmian w protokole.
- Powiadomienie o szybkiej jeździe (Ustawienia, Powiadomienia): próg 80, 100, 120 lub 140 km/h,
  domyślnie wyłączone. Liczone na telefonie odbiorcy z trasy z ostatnich 3 minut tą samą
  metodą (`peakKmh`); jedno powiadomienie na osobę na 15 minut. Bez zmian w protokole i na
  serwerze, więc działa tylko dla osób, które wysyłają pozycję w tle (dziś Android).
- sw cache v49.

Sprawdzono: `npm test` 1235 testów, 1201 przechodzi, 34 pominięte, 0 błędów;
`check-clean.sh` i `check-notification-privacy.sh` czyste. Nie sprawdzono na telefonie.

Nie zrobiono: link pomocy SOS `/help` nadal prowadzi do strony, której serwer Node nie ma;
wymaga serwowania strony pomocy (z vendorowanym Leafletem) przez relay albo osobnego
hostingu. Brak testu end-to-end powiadomienia o szybkiej jeździe (logika `peakKmh` ma testy).

---

## 2026-10-14, Claude, F6 (plan) i README

Zrobiono: rozpisano fazę 6 „Wspólne miejsca w kręgu” (F6-0 do F6-7) w `docs/PLAN.md` i
dodano otwartą decyzję D7 z czterema pytaniami do właściciela. Zaktualizowano `README.md`
do stanu po wydaniu `apk-0.21.0-16` (nazwa Blisko, kod w `starling/`, status).
Zrobiono też zrzuty ekranu aplikacji (Playwright, 390x844, oba motywy) dla właściciela.
Nie trafiły do repozytorium.

Nie zrobiono: kodu dla F6 (czeka na ADR-002 i D7).

Sprawdzono: tylko dokumenty; kodu nie zmieniano. Przez czytanie kodu: miejsca są dziś tylko
lokalne (`starling/app/js/places.js`, linia 1), czat jest jeden dla całego kręgu.

Następny krok: właściciel odpowiada na pytania z D7, potem F6-0 (ADR-002).

---

## 2026-10-14, Claude, wydanie 1.0: integracja na gałęzi `wydanie/1.0`

Zrobiono:

- Scalone do `wydanie/1.0` (PR #12 do main): F1-7 (własny serwer i linki zaproszeń),
  F1-8 (własne APK), F2-6 (polski, marka Blisko, ikony), F3 (czat, ADR-001 wariant A),
  F2-1 do F2-8 (nowy wygląd według makiet, czcionki lokalne, nawigacja z Czatem),
  F2-6b (testy e2e pod polski), F3-9 (powiadomienia czatu bez imienia i treści na
  zablokowanym ekranie, chyba że użytkownik włączy), F2-5b (przesunięcie palca z SOS
  nie wysyła już SOS po 1,2 s).
- F5-1 częściowo: przegląd bezpieczeństwa całego diffu przez osobnego agenta Claude
  (nie inny model). Pliki zamrożone bez zmian, brak XSS, sekretów i zapytań do stron
  trzecich. M1 i L1 poprawione (F3-9). Pozostałe uwagi niskie: czat jawny w IndexedDB bez
  blokady aplikacji (jak miejsca), uszkodzony zapieczętowany zapis czatu nadpisywany,
  link pomocy `/help` nie istnieje na serwerze Node.

Sprawdzono: `npm test` 1231 testów, 1197 przechodzi, 34 pominięte, 0 błędów; `e2e_wrapper`,
`e2e_chat`, `e2e_share_resume`, `e2e_qrscan`, `e2e_sheet_drag` (4 razy z rzędu) przechodzą;
`check-clean.sh` i `check-notification-privacy.sh` czyste; CI na PR #12 zielone.

Nie zrobiono: test na prawdziwych telefonach (F1-4, F5-2), iOS (D3), dodatek do
`PROTOCOL.md` o typie `chat` (plik zamrożony, opis w `starling/docs/CHAT.md`, wymaga zgody
właściciela), ekrany z makiet: zgoda przed uprawnieniami, osobny edytor miejsca,
zaproszenie jako pełna strona, ilustracja powitalna.

Do decyzji właściciela: powiadomienia o miejscach (`detailAlerts`, domyślnie wyłączone) po
włączeniu nadal mogą pokazać imię i miejsce na zablokowanym ekranie przy domyślnych
ustawieniach Androida.

---

## 2026-10-14, Claude, F2-6: aplikacja po polsku i marka Blisko

Zrobiono:

- Polski katalog `starling/app/js/strings-pl.js` pokrywa każdy tekst z
  `tools/extract-strings.mjs`. Polski jest domyślny niezależnie od języka telefonu
  (`DEFAULT_LOCALE` w `i18n.js`, `lang: "pl"` w ustawieniach), pierwszy na liście; inne
  języki zostają do wyboru, opcja „Auto” zniknęła. `i18n.js` obsługuje formy liczby mnogiej
  (`{ one, few, many, other }` przez `Intl.PluralRules`): 1 miejsce, 2 miejsca, 5 miejsc.
  „relay” w polskich tekstach to „serwer” (także w nowych tekstach F1-7).
- Marka: „Blisko” w manifeście, tytule, logotypie, O aplikacji, nazwie aplikacji na
  Androidzie, powiadomieniach i nazwie na iOS. `t()` podmienia „Starling” na „Blisko” w
  szablonach innych języków (nigdy w wartościach wpisanych przez ludzi). O aplikacji:
  „Na bazie Starling, wolnego oprogramowania na licencji GPL-3.0.” Nazwy w kodzie, pakiety
  i protokół bez zmian.
- Ikona: zielona pinezka #0B7A64 z sercem na jasnym tle; źródło nadal
  `app/icons/starling.svg`, wszystkie rastry (web, Android adaptacyjna i monochromatyczna,
  iOS, og.png) wygenerowane Chromium. Ikona na pasku stanu celowo zostaje ogólną pinezką.
- Android: domyślne `values/strings.xml` po polsku (kanały powiadomień też), values-de/es/fr/pt
  zostały, z „Blisko” zamiast „Starling”. iOS: nazwa, region `pl`, polskie prośby o
  uprawnienia. `help.html` i `privacy.html` po polsku.
- Testy: polski w tych samych sprawdzeniach kompletności co inne katalogi, nowe testy
  liczby mnogiej, marki i języka domyślnego (`test/polish-default.test.mjs`).
  `test/dom-harness.mjs` przełącza stare testy DOM na angielski po starcie. Teksty
  oczekiwane w skryptach e2e (Node i Python) zmienione na polskie.

Sprawdzono: `node --test test/*.test.mjs` po scaleniu z F1-7: 1146 testów, 1112 przeszło,
34 pominięto, 0 błędów; `tools/check-clean.sh` czysto. W Chromium przeszły
`e2e_wrapper`, `e2e_sheet_drag`, `e2e_share_resume`, `e2e_qrscan` (z `chromium` w PATH
wskazującym Chromium z Playwrighta). Zrzuty ekranu w `wydanie-1.0/polski/`.

Sprawdzono tylko przez czytanie: skrypty Python/Marionette (`e2e_marionette`, `e2e_v2_ui`,
`e2e_places`, `e2e_lock`), bo tu nie ma Firefoksa; budowanie Androida i iOS (zrobi CI).

Nie zrobiono: sekcje marketingowe strony WWW (tylko web, usuwane w aplikacji) zostały po
angielsku; nowy wygląd należy do zadania UI.

Pytania do właściciela: czy wymuszać polski także na telefonie w innym języku (teraz tak);
czy usunąć values-de/es/fr/pt na Androidzie, żeby powiadomienia zawsze były po polsku.

---

## 2026-10-14, Claude, F1-7: relay rodziny i linki zaproszeń bez starlingmap.app

Zrobiono:

- Domyślny relay z budowania, nie z gita. `starling/app/js/build-config.js` w repo ma pusty
  `BUILD_RELAY`; Gradle (`syncWebAssets`) nadpisuje go w `build/webassets` wartością z
  `RELAY_URL` i ustawia z niej host App Links (`manifestPlaceholders["relayHost"]`) oraz
  `BuildConfig.RELAY_HOST` (używane przez `MainActivity.APP_HOST`). Bez `RELAY_URL`
  host to zarezerwowany `relay.invalid`, a aplikacja przy pierwszym uruchomieniu prosi o
  adres relaya (nowy arkusz „Connect to your family relay”) i blokuje tworzenie kręgu oraz
  dołączanie z linku bez relaya. `tools/gen-build-config.mjs` robi to samo dla innych
  budowań; ta sama reguła walidacji co w Gradle (test pilnuje zgodności).
- `env.js`: zamiast stałej `https://starlingmap.app` jest `defaultRelay` z build config;
  linki zaproszeń w aplikacji budowane na originie relaya rodziny (dwuczęściowe, gdy
  relay to ten wbudowany; trzyczęściowe z relayem, gdy ktoś wpisał inny).
- Usunięto link „What Starling is and how it works” do starlingmap.app ze startu w
  aplikacji i placeholder `https://starlingmap.app` w ustawieniach.
- Relay: `assetlinks.json` z `ANDROID_PACKAGE` i `ANDROID_CERT_SHA256` (domyślnie dane
  upstreamu, błędna lub połowiczna konfiguracja daje 500). Gdy `ANDROID_PACKAGE` jest
  ustawione, `GET /` zwraca statyczną polską stronę dla zaproszenia otwartego w
  przeglądarce. `relay/server.mjs` przekazuje obie zmienne ze środowiska. Logiki podpisów
  nie dotykano.
- CI: `RELAY_URL` z sekretów tylko do kroku budowania APK (adres nie jest wypisywany);
  krok podpisu wypisuje `ANDROID_CERT_SHA256=...` (też w Summary).
- `docs/WDROZENIE-CT8.md`: kroki dla właściciela.
- Testy: `test/family-build.test.mjs` (nowy), zmienione `test/env.test.mjs` (stare testy
  zakładały starlingmap.app jako domyślny relay w aplikacji; teraz sprawdzają relay z
  build config i brak relaya), nowy przypadek w `test/main-guards.test.mjs`. Skrypty e2e
  (`e2e_wrapper`, `e2e_share_resume`, `e2e_qrscan`) używają `RELAY_URL=https://relay.e2e.test`
  przez `serve_local.mjs`.

Sprawdzono: wynik bazowy przed zmianą 1118 testów, 1084 przeszło, 34 pominięto, 0 błędów.
Po zmianie: 1140, 1106 przeszło, 34 pominięto, 0 błędów. `check-clean.sh` czysty.
E2E w Chromium: `e2e_wrapper`, `e2e_share_resume`, `e2e_qrscan` przechodzą (w tym dołączenie
skanem QR). Zrzut ekranu arkusza pierwszego uruchomienia bez relaya obejrzany.

Sprawdzono tylko przez czytanie: zmiany Gradle, manifestu i Kotlina (brak SDK; pierwsze
prawdziwe sprawdzenie to CI), weryfikacja App Links na telefonie, krok CI z odciskiem.

Nie zrobiono: strona `/help` (link pomocy awaryjnej dla osób bez aplikacji) nie jest
serwowana przez relay na Node; iOS bez zmian; `privacy.html` i metadane `<head>` w
`index.html` nadal opisują starlingmap.app (to tekst, nic nie jest pobierane). Teksty
nowego arkusza są po angielsku jako klucze i przetłumaczone na es/de/fr/pt; polskie
tłumaczenie należy do F2-6 (test pokrycia go wymusi). Propozycja:
„Połącz z relayem rodziny”, „Wpisz adres relaya rodziny.”, „Ta aplikacja nie ma
wbudowanego adresu relaya. Wpisz adres relaya rodziny, na przykład
https://relay.example.org. Cała rodzina używa tego samego, a do czasu jego ustawienia nic
nie jest nigdzie wysyłane.” Klucz „What Starling is and how it works &#8599;” zniknął z
aplikacji, więc nie trzeba go tłumaczyć.

Następny krok: właściciel dodaje sekret `RELAY_URL`, po budowie przepisuje odcisk z logu do
`~/start-relay.sh` (`ANDROID_PACKAGE=app.kidslocation`, `ANDROID_CERT_SHA256=...`) i
restartuje relay; potem F1-4 (dwa telefony, link i QR).

---

## 2026-10-14, Claude, F1-8b: wydanie także z ręcznego uruchomienia

Klucz rodziny dodany przez właściciela. Ręczny przebieg „Aplikacja CI” na `main`
(run 38579655710) podpisał APK (krok podpisu: success, artefakt `kidslocation-signed`), ale
wydania nie utworzył, bo warunek wymagał zdarzenia `push`. Poprawka: wydanie powstaje na
`main` przy każdym zdarzeniu poza `pull_request`. Po scaleniu tego PR pierwsze wydanie
powstanie samo (zmiana dotyka pliku workflow, więc uruchamia CI na `main`).

---

## 2026-10-14, Claude, F1-8: własne APK z aktualizacjami

Zrobiono:

- `starling/android/app/build.gradle.kts`: `applicationId` = `app.kidslocation` (namespace
  Kotlina bez zmian, żeby nie ruszać kodu), `versionCode` = 2100 * 1000 + `FAMILY_BUILD`
  (numer przebiegu CI). Podbicie wersji w upstreamie podnosi część wysoką, więc numer
  zawsze rośnie.
- CI (`.github/workflows/aplikacja.yml`, zadanie `android`): jeśli istnieją sekrety
  `ANDROID_KEYSTORE_B64` i `ANDROID_KEYSTORE_PASSWORD`, podpisuje APK (`apksigner`, alias
  `rodzina`), wrzuca je jako artefakt, a na `main` tworzy wydanie `apk-<wersja>-<numer>`
  (dla Obtainium). Bez sekretów wszystko działa jak dotąd, krok podpisu jest pomijany.
- `.github/workflows/klucz-podpisu.yml`: jednorazowe, ręczne utworzenie klucza i hasła,
  oddane jako prywatny artefakt na 1 dzień. Klucz nie trafia do repo ani do rozmowy.
- `docs/PODPIS-APK.md`: kroki dla właściciela i Obtainium.

Sprawdzono: składnia YAML obu workflow (parser). Budowy Androida lokalnie nie ma (brak
SDK w kontenerze), więc pierwszym sprawdzeniem jest CI na tym PR.

Nie zrobiono (osobne zadania): linki zaproszeń i App Links nadal wskazują
`starlingmap.app` (`AndroidManifest.xml` linia 69, `relay/src/index.js` linia 374 ma
`package_name` `app.starlingmap`); to F1-7. Nazwa aplikacji na ekranie nadal „Starling”
(F2-6). iOS bez zmian (D3 otwarta).

Uwaga dla rodziny: to nowa aplikacja obok ewentualnie zainstalowanego Starlinga, krąg
trzeba w niej założyć od nowa.

---

## 2026-10-14, Claude, F0-4: kod aplikacji w tym repozytorium (D4 = B)

Zrobiono:

- Właściciel wybrał D4 = B i zdjął zakaz pisania kodu (karta decyzji w projekcie, 14.10).
- Zaimportowano `Jack4B/starling` (0.21.0, `8ec6dad`, 234 commity) do `starling/` przez
  `git subtree add`, z pełną historią. Licencja GPL-3.0-or-later zostaje w `starling/LICENSE`.
- Dodano `.github/workflows/aplikacja.yml`: testy na Ubuntu z Node 22 i 24, `check-clean`,
  kontrola prywatności powiadomień, budowa niepodpisanego APK z kontrolą uprawnień.
  Względem CI forka: bez macOS i Windows (minuty w prywatnym repo), iOS tylko ręcznie
  (`workflow_dispatch` z opcją `ios`), bez lustra GitLab. Uruchamia się tylko przy
  zmianach w `starling/`.
- Zaktualizowano `AGENTS.md` (ścieżki, testy, upstream), D4 w `DECYZJE.md`, F0-4 w `PLAN.md`.

Sprawdzono (uruchomione w `starling/` na Node 22.22.0, po `npm ci` i
`bash tools/sync-vendor.sh`): `node --test test/*.test.mjs` daje 1118 testów, 1084 przeszło,
34 pominięto, 0 nie przeszło (tak samo jak w forku). `bash tools/check-clean.sh`: czysto.

Nie sprawdzono: nowy workflow nie był jeszcze uruchomiony na GitHubie (pierwszy przebieg
na tym PR). Budowy Androida lokalnie nie uruchamiano.

Następny krok: F1-7 (własny applicationId, klucz podpisu, wersje, domyślny relay i linki
zaproszeń poza starlingmap.app), równolegle F1-4 (test dwóch Androidów na relayu CT8).
Otwarte PR-y z dokumentami (#1 do #6, #8) mają wpisy w HANDOFF i będą wymagały rebase.

---

## 2026-10-14, Claude, przekazanie do nowej sesji

Dodano `docs/KONTEKST-ROZMOWY.md` (streszczenie rozmowy, ograniczenia, pytania) i źródła
makiet w `docs/makiety/zrodla/`. Kodu nie zmieniano. Nowa sesja zaczyna od
`docs/KONTEKST-ROZMOWY.md`.

---

## 2026-10-14, Claude, faza 0 (przygotowanie)

Zrobiono:

- Przeanalizowano fork `Jack4B/starling` w wersji 0.21.0 (commit `8ec6dad`): README,
  `SELF-HOSTING.md`, `IOS.md`, `PROTOCOL.md`, relay, strukturę `app/`, `android/`, `ios/`.
  Wyniki w `docs/ARCHITEKTURA.md`.
- Uruchomiono testy jednostkowe na Node 22.22: 1118 testów, 1082 przeszło, 34 pominięto,
  2 nie przeszły. Oba to kontrola istnienia plików Leaflet w `/vendor/` (brak
  `tools/sync-vendor.sh`), nie błąd kodu. Repo wymaga Node 24; nie sprawdzono, czy na 24
  jest tak samo.
- Przygotowano makiety interfejsu w motywie jasnym i ciemnym oraz tokeny (`docs/DESIGN.md`).
- Spisano plan (`docs/PLAN.md`), decyzje (`docs/DECYZJE.md`) i zasady dla modeli.

Nie zrobiono:

- Nie zmieniano kodu aplikacji. Nie uruchamiano relaya. Nie testowano na urządzeniach.
- Nie sprawdzano CT8 (wersja Node, długo działające procesy).
- Makiety nie były sprawdzane wizualnie ani na prawdziwym ekranie.

Repozytorium `Jack4B/kidsLocation` założył właściciel; Claude wgrał do niego tę zawartość
na `main` (commit `5ffc0c8`). F0-3 jest w połowie: zostaje podpięcie Gemini i Groka.

Następny krok: właściciel wykonuje F0-1 i F0-2 oraz podpina Gemini i Groka; potem F0-5 i F1-1.

Pytania do właściciela: wynik `node -v` na CT8; czy jest Mac; gdzie ma leżeć kod (D4).

---

## 2026-10-14, Claude, F3 czat (gałąź `zadanie/F3-czat`)

Wynik bazowy przed zmianą (z `origin/wydanie/1.0`, po `npm ci` i `tools/sync-vendor.sh`):
1118 testów, 1084 przeszło, 34 pominięto, 0 nie przeszło.

Zrobiono:

- Czat rodzinny według ADR-001, wariant A: typ `t:"chat"` w strumieniu członka, koperta
  `{v:2, ts, t:"chat", k, q, x}`, budżet 402 B na tekst, miękkie 280 znaków. Bez zmian
  w `crypto.js`, `wire.js`, `PROTOCOL.md` i relayu.
- `app/js/chat.js` (format, budżet, archiwum, luki, kolejka FIFO, kontroler),
  `app/js/chatview.js` (`mountChat`), `app/css/chat.css`, gałąź odbioru w `net.js`,
  podpięcie w `main.js` (przycisk w narzędziach arkusza, archiwum przez `atRestForm`,
  wipe, powiadomienia, linie miejsc w osi).
- Android: kanał „Wiadomości” (`events_chat`), ogólny tekst na ekranie blokady.
- Testy: `test/chat*.test.mjs` (59 nowych), w tym dwóch członków przez prawdziwy kod
  relaya. Zaktualizowane istniejące testy (zmiana zamierzona): `detail-alerts`,
  `notify-kinds`, `sw-manifest`, lista plików w `i18n`.
- E2E w przeglądarce: `test/e2e_chat.mjs` (dwa konteksty Playwright, lokalny relay przez
  `test/serve_local.mjs`); zrzuty w `/mnt/project-files/wydanie-1.0/czat/`.
- Dokumentacja: `docs/adr/ADR-001-czat.md` (przyjęty, sekcja decyzji i opis protokołu),
  `starling/docs/CHAT.md`, `docs/nowe-teksty-F3.md`.

Wynik po zmianie: 1178 testów, 1144 przeszło, 34 pominięto, 0 nie przeszło. Po scaleniu
nowszego `wydanie/1.0` (F1-7) do gałęzi: 1200 testów, 1166 przeszło, 34 pominięto,
0 nie przeszło; E2E czatu przechodzi. Po drugim scaleniu (F2-6: polski domyślnie, Blisko)
teksty czatu są w `strings-pl.js` z formami mnogimi, kanał „Wiadomości” w domyślnym
`values/strings.xml`; wynik: 1206 testów, 1172 przeszło, 34 pominięto, 0 nie przeszło;
E2E przechodzi po polsku, zrzuty odświeżone.
`check-clean.sh` i `check-notification-privacy.sh` przechodzą.

Nie zrobiono lub nie sprawdzono:

- Build Androida, prawdziwy telefon, iOS, dwa konteksty JS na Androidzie.
- F3-7 (pole możliwości w `loc`).
- Dopisek do `PROTOCOL.md` (plik zamrożony; wymaga zgody właściciela).
- Czat na kanale poprzedniej generacji w czasie re-key jest pomijany (widać lukę).

Następny krok: recenzja i scalenie przez prowadzącego; decyzje do ewentualnej zmiany przez
właściciela są w sekcji „Decyzje przyjęte 2026-10-14” w ADR-001.

---

## 2026-10-14, Claude, F2 nowy wygląd (gałąź `zadanie/F2-1-nowy-wyglad`)

Wynik bazowy przed zmianą (z `origin/wydanie/1.0`, po `npm ci` i `tools/sync-vendor.sh`):
1118 testów, 1084 przeszło, 34 pominięto, 0 nie przeszło.

Zrobiono (F2-1 do F2-5, F2-7, F2-8 według makiet i przeglądu z 2026-10-14):

- Tokeny jasne i ciemne w `app/css/tokens.css` (motyw systemu albo ręczny), z poprawkami
  przeglądu: `--warn` #95500A w jasnym, osobny `--outline` na obramowania kontrolek,
  obwódka pływających przycisków w ciemnym. Fonty Figtree i Bricolage Grotesque (OFL)
  kopiowane z npm przez `tools/sync-vendor.sh` do `app/vendor/fonts`, bez Google Fonts.
- Mapa: pigułka kręgu, okrągłe przyciski (styl mapy, pokaż wszystkich, moja pozycja),
  znaczniki z inicjałem i podpisem, „brak sygnału” przerywaną linią, miejsca z podpisem.
  Arkusz z kartami osób przewijanymi w bok, „Przytrzymaj SOS” na krawędzi arkusza.
- Dolna nawigacja: Mapa, Czat (czat z F3, licznik nieprzeczytanych w kolorze akcentu),
  Miejsca, Krąg. Karta osoby z chipami, akcjami, osią „Ostatnia godzina” z trasy
  (`app/js/timeline.js`) i wierszem tożsamości. Ekran Krąg; Ustawienia są pod
  „Wszystkie ustawienia” (koło zębate zniknęło z pigułki).
- F2-2: mapa przed pierwszym odczytem pokazuje zapisane miejsca albo Polskę (zoom 6),
  po pierwszym odczycie przechodzi na użytkownika w zoomie ulic, chyba że ktoś już
  przesunął mapę. Własna pozycja nie jest nigdzie zapisywana (prywatność).
- Teksty: polskie w `strings-pl.js`, lista w `docs/nowe-teksty-F2-1.md`.
- Testy: `test/timeline.test.mjs`, `test/redesign-nav.test.mjs`. Zmiana zamierzona
  w istniejących: `place-pick` i `units` otwierają Ustawienia przez `openSettings()`;
  skrypty e2e otwierają Ustawienia z zakładki Krąg i Miejsca z zakładki; `e2e_sheet_drag`
  sprawdza przewijanie na pełnej wysokości z wypełniaczem; `e2e_chat` otwiera czat zakładką.

Wynik po zmianie (po scaleniu F1-7, F2-6 i F3): 1225 testów, 1191 przeszło, 34 pominięto,
0 nie przeszło. `check-clean.sh` przechodzi. E2E w Chromium: `e2e_chat`, `e2e_sheet_drag`,
`e2e_share_resume`, `e2e_qrscan` przechodzą; `e2e_wrapper` ma 7 niepowodzeń z F2-6
(oczekuje angielskich tekstów i hiszpańskiego z systemu), niezwiązanych z wyglądem.
Zrzuty: `/mnt/project-files/wydanie-1.0/wyglad/`.

Nie zrobiono lub nie sprawdzono:

- Skrypty e2e w Pythonie (Firefox/Marionette) zaktualizowane, ale nieuruchomione.
- Ekran zgody na lokalizację przed pytaniem systemu (start-2): nowa funkcja, poza zakresem.
- Ekran powitalny według start-1 (ilustracja, lista zaufania): zostawiony, bo logo
  i treść strony startowej należą do zadania marki.
- Edytor miejsca jako osobny ekran z podglądem mapy (miejsca-2): jest rozwijany wiersz.
- Zaproszenie jako strona z przyciskami obok siebie (zaproszenie-1): zostało arkuszem.
- Przegląd na prawdziwym telefonie (F2-8), build Androida.

Następny krok: recenzja i scalenie przez prowadzącego.

## 2026-10-14, Claude, F3-9 prywatność powiadomień czatu (gałąź `zadanie/F3-9-prywatnosc-powiadomien`)

Wynik bazowy przed zmianą: 1225 testów, 1191 przeszło, 34 pominięto, 0 nie przeszło.

Zrobiono:

- M1 z przeglądu bezpieczeństwa: powiadomienie o wiadomości w tle bez `chatOnLock` mówi
  tylko „Nowa wiadomość” (bez imienia i treści) w wersji prywatnej i publicznej. Android
  pokazuje wersję prywatną na zabezpieczonym ekranie blokady, gdy w systemie jest włączone
  „pokazuj całą treść” (domyślnie), więc wcześniej imię, a przy `chatPreview` także treść,
  wyciekały na ekran blokady. Teraz imię tylko przy `chatOnLock`, treść tylko przy
  `chatOnLock` i `chatPreview`. Warunek jest w `chatNotice` (`app/js/chat.js`) i drugi raz
  w `Events.postDetail` (Kotlin), który dla czatu bez `onLock` w ogóle nie używa słów
  ze strony. Toast w aplikacji bez zmian.
- Przełączniki w panelu informacji czatu: najpierw „Pokazuj w powiadomieniach, kto
  napisał” (`chatOnLock`), potem „Pokazuj też treść wiadomości” (`chatPreview`). Klucze
  ustawień bez zmian.
- `tools/check-notification-privacy.sh` sprawdza teraz pola `setContentTitle/Text`
  (tylko `heading`, `text`, `publicHeading`, `publicText`), sposób, w jaki `show()`
  je wylicza, gałąź czatu w `postDetail` oraz, przez `node`, że `chatNotice` bez
  `chatOnLock` nie zawiera imienia ani treści. Sprawdzone mutacjami: każda z sześciu
  wprowadzonych regresji kończy skrypt błędem.
- L1: notatka o luce w czacie nie pokazuje absurdalnej liczby. Powyżej 999 (`GAP_SHOWN_MAX`)
  mówi „nie udało się odczytać części wiadomości”.

Testy: `node --test test/*.test.mjs`: 1230, 1196 przeszło, 34 pominięto, 0 nie przeszło.
`e2e_chat.mjs` w Chromium przechodzi. `check-clean.sh` i `check-notification-privacy.sh`
przechodzą.

Nie zrobiono lub nie sprawdzono:

- Build Androida i test na telefonie (brak SDK).
- Ścieżka `detailAlerts` (miejsca) ma ten sam wzorzec: przy `detailAlerts` włączonym
  i `detailOnLock` wyłączonym imię i miejsce są w wersji prywatnej, więc przy domyślnym
  ustawieniu systemu widać je na ekranie blokady. To funkcja włączana świadomie, ale
  opis przełącznika obiecuje ogólny ekran blokady. Do decyzji właściciela.
- Kto miał `chatPreview` bez `chatOnLock`, po aktualizacji dostaje tylko „Nowa wiadomość”.

Następny krok: recenzja i scalenie przez prowadzącego.
