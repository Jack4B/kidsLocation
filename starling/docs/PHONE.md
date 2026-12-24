# Finding a phone

Someone in the circle can make another phone ring at full volume, or put a number
to call on its lock screen, and every phone says what may stop it from sharing.
Code: `app/js/phone.js`, `Find.kt`, `ui/FindActivity.kt`, `ui/PhoneActivity.kt`.

## Wire format

One plaintext type, `t: "phone"`, in the member's own stream: sealed, padded and
signed like a position or a chat message. The relay cannot tell it apart by type
or size. After the sender's `v` and `ts`:

    { t: "phone", op: "ring" | "quiet" | "found", to, w }
    { t: "phone", op: "lost", to, w, tel, x }
    { t: "phone", op: "pin", to, w, k, h }
    { t: "phone", op: "state", p, m, rc, ri, lc, lo, pc, g }

- `to`: member id of the phone the order is for. `w`: time of the order, in ms.
- `tel`: at most 20 characters, digits with an optional leading `+`, spaces,
  brackets and dashes. `x`: at most 140 characters and 280 bytes as JSON.
- `p`: problems, any of `location-off`, `restricted`, `killed`, `autostart`, `saver`,
  `coarse`, `optimized`. `m`: maker, for the right instructions.
- `k`, `h`: salt and PBKDF2 hash of a new parent PIN (`shareguard.js`), in base64.
- `pc`: `w` of the last PIN order obeyed. `g`: 1 while the phone is in child mode.
- `rc`, `lc`: `w` of the last ring and lost order this phone obeyed. `ri`, `lo`: 1
  while it rings or shows the message.

The longest message fits the 512-byte pad with the usual 24-byte reserve
(`test/phone.test.mjs`). Older versions drop the type, so an order to one does nothing.

## Rules

- An order is obeyed once. The newest `w` wins, for the ring and for the message
  separately. An order from more than 5 minutes ahead of the phone's clock is refused.
- A ring older than 30 minutes stays silent, and the sender is told it was missed. It
  rings for 3 minutes at most.
- A sharing phone wakes every 2 minutes to listen (`LocationPlan.LISTEN_MS`), on an exact
  alarm, because the page's own timers stand still while the phone sleeps. The page polls
  each time (`poller.listen`) and the phone stays awake until it has read the answer.
- The ring tries the phone's alarm sound, its ringtone, any system sound, and last a tone
  it makes itself. The notification vibrates until it is answered. The sharing report says when it rang and with what.
- While one of the app's own screens is open over the map, the page is kept running
  (`PageHost.onScreen`): a frozen page neither sends an order nor reports what became of it.
- A new PIN is taken only by a phone that is in child mode, and only for 24 hours. It
  replaces the old one, so child mode never lapses. A PIN set on the phone itself
  makes every earlier order void. A phone in child mode cannot send one.
- An order that was not answered is sent again every 3 hours, for 14 days, because
  the relay forgets after 24 hours. A resend keeps its `w`. An answer, or a newer
  order from anyone, ends it.
- Every phone sends its own state when it changes, at most every 5 minutes, and
  every 6 hours. Only while it shares. Answers to orders go out at once.

## What this changes in the threat model

- Anyone in the circle can ring any phone in it and write on its lock screen. That
  is the point, and it is the same trust as seeing each other on the map.
- Anyone in the circle whose own phone is not in child mode can replace the parent PIN.
  The circle also gets the hash of the new PIN, and a short PIN can be guessed from it.
  Child mode guards against a child, not against the family.
- The number and the text are for a stranger: they are shown on a locked phone on
  purpose. No map, name or button there leads into the app. Taking the message down
  on the phone needs its unlock, if it has one.
- The orders and the shown message are kept on the phone without encryption at rest,
  because the page or the wrapper must know them while the app is locked.
- The relay learns nothing new: it sees one more padded post.
