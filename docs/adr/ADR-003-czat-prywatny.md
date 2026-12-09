# ADR-003: Prywatny czat 1-na-1 z konkretnym członkiem rodziny (`t: "dm"`)

Status: **przyjęty 2026-12-09** (na zlecenie właściciela, zadanie F3-10).

## Kontekst

Czat rodzinny z ADR-001 (`t: "chat"`) trafia do wszystkich członków kręgu. Właściciel potrzebuje
możliwości napisania prywatnej wiadomości do konkretnego członka rodziny (np. rodzic do rodzica
albo rodzic do dziecka) bez pokazywania jej pozostałym osobom w kręgu.

Jednocześnie obowiązują zasady projektu:
- pliki zamrożone (`starling/app/js/crypto.js`, `starling/app/js/wire.js`, `starling/docs/PROTOCOL.md`,
  logika podpisów w relayu) pozostają nietknięte,
- serwer pośredniczący (relay) nie może odróżnić wiadomości 1-na-1 od zwykłego czatu ani od pozycji
  GPS (identyczny rozmiar 528 B szyfrogramu po dopełnieniu `PAD_LEN = 512`),
- zero nowych zależności uruchomieniowych.

## Decyzja

Dodajemy typ wiadomości `t: "dm"` przesyłany w istniejącym strumieniu członka (jak `chat` i `place`),
z dodatkową wewnętrzną warstwą szyfrowania ECDH P-256 + AES-256-GCM wyłącznie między nadawcą a
wskazanym odbiorcą, zaimplementowaną w osobnym module `starling/app/js/dm.js`.

### Koperta na drucie (wewnątrz zaszyfrowanej ramki kręgu)

```json
{"v":2,"ts":<ms>,"t":"dm","to":"<32 hex memberId>","k":"<11 b64u>","q":<int >= 1>,"ct":"<b64u>"}
```

### Kryptografia warstwy wewnętrznej (`app/js/dm.js`)

Każdy członek kręgu ma już przypięty klucz publiczny uzgadniania kluczy ECDH P-256 (`epk`) związany z
jego `memberId` oraz lokalny, nieeksportowalny klucz prywatny `identity.ecdhPrivate`.

1. Wspólny sekret: `shared = ECDH(myEcdhPrivate, peerEpk)` (256 bitów).
2. Wyprowadzenie klucza wiadomości i IV przez HKDF-SHA-256 (sól: 32 bajty zer):
   - `dmKey = HKDF(shared, info = "starling/v2/dm/key|" + from + "|" + to + "|" + k + "|" + q)` (32 B, AES-256-GCM)
   - `iv = HKDF(shared, info = "starling/v2/dm/iv|" + from + "|" + to + "|" + k + "|" + q)` (12 B)
3. AAD: `UTF-8("starling/v2/dm|" + from + "|" + to + "|" + k + "|" + q)`.
4. Szyfrogram: `ct = b64uEncode(AES-GCM-Encrypt(dmKey, iv, aad, UTF-8(text)))`.

Dlaczego nie włączamy `ts` do `dmKey`/`iv`: `sender.send()` przydziela ścisłe rosnące `ts` dopiero przy
wysłaniu, a przy ponowieniu (`retry`) ten sam wpis `(k, q, x)` dostaje nowe `ts`. Dzięki oparciu o
losowy 64-bitowy `k` i `q` każda nowa wiadomość ma unikalny klucz i IV, a ponowienie wysyła identyczny
szyfrogram dla tego samego tekstu.

### Własności bezpieczeństwa

- **Poufność wobec reszty kręgu:** pozostali członkowie otwierają zewnętrzną ramkę kluczem kręgu,
  widzą jedynie `to`, `k`, `q` oraz szyfrogram `ct`, którego nie potrafią odszyfrować bez klucza
  prywatnego ECDH nadawcy lub odbiorcy.
- **Forward secrecy wobec serwera i osób spoza kręgu:** zapewnia je istniejący 10-minutowy ratchet
  zewnętrznej ramki kręgu.
- **Autentyczność:** zewnętrzny podpis Ed25519/P-256 oraz AAD wewnętrznej warstwy wiążą nadawcę,
  odbiorcę i numer wiadomości.
- **Limit rozmiaru:** koperta z maksymalnymi `ts`, `q` i pustym `ct` zajmuje 126 B. W limicie
  `PAD_LEN - PAD_RESERVE = 488 B` zostaje 362 znaków base64url, co mieści `DM_TEXT_BUDGET = 255 B`
  tekstu UTF-8 (miękki limit `DM_SOFT_CHARS = 220`).

### Przechowywanie i prywatność powiadomień

- Wiadomości 1-na-1 trafiają do tego samego archiwum lokalnego (`chat.js`, `atRestForm`), z polem
  `peer: <memberId>` oraz osobnymi znacznikami nieprzeczytanych `reads[peer]`.
- Czyszczone w całości przez panic wipe, kod przymusu, wyczyszczenie danych i opuszczenie kręgu.
- Powiadomienia używają tego samego kanału `events_chat` i tej samej kontroli ekranu blokady
  (`chatOnLock`, `chatPreview`) sprawdzanej przez `tools/check-notification-privacy.sh`.
