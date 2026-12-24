# Kod aplikacji Blisko

Ten katalog to kod aplikacji Blisko: interfejs (`app/`), opakowanie Androida (`android/`),
relay (`relay/`), testy (`test/`) i narzędzia (`tools/`). Opis projektu, plan i zasady
pracy są w głównym `README.md` i w `docs/` repozytorium.

Blisko bazuje na otwartym projekcie [Starling](https://github.com/munzzyy/starling)
(munzzyy/starling). Kod jest udostępniony na licencji GPL-3.0-or-later, pełny tekst
w pliku `LICENSE`. Noty o prawach autorskich w plikach źródłowych zostają bez zmian.

Podpisy Ed25519 w Androidzie liczy BouncyCastle (Legion of the Bouncy Castle Inc., licencja MIT,
https://www.bouncycastle.org/licence.html).

Testy: Node 22.22 lub nowszy, potem w tym katalogu

```
npm ci
bash tools/sync-vendor.sh
node --test test/*.test.mjs
```
