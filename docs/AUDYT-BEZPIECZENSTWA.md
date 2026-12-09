# Raport przeglądu bezpieczeństwa i prywatności (F5-1)

Zakres przeglądu: całość zmian z serii PR-ów `#41` (`F5-23`), `#42` (`F5-24`), `#43` (`F3-10`), `#44` (`F2-12`) oraz `#45` (`F5-25` / wydanie `0.22.0`) względem `main`.

## Lista kontrolna z `AGENTS.md`

| Punkt kontrolny | Wynik | Szczegóły i weryfikacja |
|---|---|---|
| Pliki zamrożone (`crypto.js`, `wire.js`, `PROTOCOL.md`, `relay/`) | **OK (0 zmian)** | Zweryfikowano `git diff --name-only main -- starling/app/js/crypto.js starling/app/js/wire.js starling/docs/PROTOCOL.md starling/relay/` -> pusty wynik. |
| Nowe zależności uruchomieniowe | **OK (0 nowych)** | `starling/package.json` nie dodaje żadnych zależności uruchomieniowych; `dm.js` korzysta wyłącznie ze standardowego `crypto.subtle` (WebCrypto). |
| Żądania sieciowe i prywatność | **OK** | Jedyne nowe wywołanie `fetch()` to `checkAppUpdate` w `starling/app/js/main.js` (`GET <origin>/app-version.json` wyłącznie do własnego relaya rodziny przez `https://`, z twardą walidacją tego samego `origin` dla `apkUrl`). Potwierdzone przez `test/family-build.test.mjs` (jedynym dozwolonym hostem zewnętrznym pozostaje `tile.openstreetmap.org`). |
| Ochrona przed XSS (`innerHTML` / DOM) | **OK** | Przeszukanie całego diffu JS pod kątem `innerHTML`, `outerHTML`, `insertAdjacentHTML`, `eval`, `new Function` -> 0 trafień. Wszystkie imiona, nazwy miejsc i odszyfrowane wiadomości DM trafiają do DOM wyłącznie przez `textContent` / `createElement`. |
| Limit 512 B UTF-8 i kryptografia DM (`ADR-003`) | **OK** | `starling/app/js/dm.js` wymusza `PAD_LEN - PAD_RESERVE` (488 B) dla najdłuższej koperty `{v, ts, t:"dm", to, k, q, ct}`. Wyprowadzanie klucza P-256 ECDH + HKDF-SHA-256 + AES-256-GCM wiąże klucz, IV i AAD z `(from, to, k, q)`. Test `test/dm-chat.test.mjs` potwierdza, że trzeci członek tego samego kręgu nie może odszyfrować `ct` ani podszyć się pod `selfId`, a najdłuższa polska wiadomość UTF-8 mieści się w 488 B. |
| Prywatność powiadomień na ekranie blokady | **OK** | `starling/tools/check-notification-privacy.sh` oraz `test/notify-kinds.test.mjs` i `test/notify-words.test.mjs` przechodzą bez błędów. Wiadomości DM przechodzą przez istniejący `chatNotice` + `notifyDetail`. |
| Cisza nocna vs alarmy SOS | **OK** | W `starling/app/js/main.js` (`notifyEvent`) warunek `if (!urgent && state.settings.quietHours === true && isQuietHours()) return;` gwarantuje, że `kind === "sos"` nigdy nie jest wyciszany. |
| Uprawnienia Androida | **OK** | Job `android` w CI weryfikuje `aapt2 dump permissions` na zbudowanym `app-release-unsigned.apk` — brak nowych uprawnień w manifeście. |
| Higiena kodu i tłumaczenia | **OK** | `bash tools/check-clean.sh` czysto (brak półpauz/pauz/śladów AI w `starling/`); `test/i18n.test.mjs` potwierdza 100% pokrycia we wszystkich 5 katalogach (`pl/de/es/fr/pt`) oraz brak martwych kluczy. |
| Motyw jasny/ciemny, kontrast, cele dotyku | **OK (kod)** | Wszystkie nowe kontrolki (`.cht-thread`, przyciski w `openReadinessSheet`, przełącznik ciszy nocnej) mają co najmniej `48 px` wysokości i używają wyłącznie tokenów z `tokens.css`. |

## Co pozostaje do sprawdzenia na fizycznych telefonach (`F5-2`)

1. Skuteczność intencji `SystemKill.openHelp` na prawdziwych telefonach Realme/OPPO/OnePlus, Samsung, Huawei/Honor i Vivo (fallback do ekranu szczegółów aplikacji jest zaimplementowany na wypadek braku aktywności producenta).
2. Zachowanie trybu podejścia GPS (`setApproachMode`) i braku fałszywych alertów wyjścia z domu/szkoły w realnych warunkach przełączania stacji bazowych.
3. Wywołanie natywnego linku `geo:` z karty osoby (otwarcie OsmAnd / Google Maps) oraz wizualna ocena nowego UI w obu motywach na ekranie telefonu.

*Uwaga formalna (`AGENTS.md`): przegląd sporządził ten sam model jako końcowe sprawdzenie przed wydaniem `0.22.0` na prośbę właściciela; niezależną recenzję drugiego modelu (Claude) warto wykonać po scaleniu lub przy kolejnym wydaniu.*
