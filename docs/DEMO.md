# A three-minute demo

Everything below was run against `./run.sh` on this machine; the outputs are copied from the screen.
Two terminals are enough: one for the app, one for `curl`.

```sh
cd catatlah && sh build.sh && ./run.sh      # http://127.0.0.1:8080
```

The cover page has **Test account · test / 12345678** (a month of sample data and a guided tour). If you
want a clean book, use **Sign up** instead. The `curl` lines below assume a fresh account called `aina`.

---

## 0 · The claim (10 s)

> A ledger for Malaysian students where **Java decides every number**, the AI only puts it into words,
> and nothing reaches the book without the student's confirm.

Say that, then show the book: Today (safe spend per day), Ledger, Write, Decide, Owed, Companion, Me.

## 1 · Money that is right (60 s)

**One sentence, with a separator** — the bug that would have made this RM 1.00:

```sh
curl -s -c /tmp/cj -H 'Content-Type: application/json' \
  -d '{"username":"aina","password":"password123"}' http://127.0.0.1:8080/api/register
curl -s -b /tmp/cj -H 'Content-Type: application/json' \
  -d '{"sentence":"lunch RM 1,234.50 nasi lemak"}' http://127.0.0.1:8080/api/entries/parse
```

```json
{"amount":{"sen":123450,"text":"RM 1,234.50"},"description":"Lunch nasi lemak","category":"Food",
 "question":null}
```

**A receipt, with service charge and SST** (paste into **Write → Receipt**, or):

```sh
curl -s -b /tmp/cj -H 'Content-Type: application/json' \
  -d '{"text":"RESTORAN NAM SENG\n15/11/2026\nChicken Rice 60.00\nTeh Tarik 10.00\nSERVICE CHARGE 10% 7.00\nSST 6% 4.20\nTOTAL 81.20"}' \
  http://127.0.0.1:8080/api/receipt
```

```json
{"verdict":"OCR_CONFIRMED","total":{"text":"RM 81.20"},"tax":{"text":"RM 4.20"},
 "serviceCharge":{"text":"RM 7.00"},"reasons":["All fields are clear and the items add up."]}
```

**"Can I afford this?"** — set cash and payday, then ask:

```sh
curl -s -b /tmp/cj -H 'Content-Type: application/json' -d '{"cash":"500","payday":"25"}' \
  http://127.0.0.1:8080/api/profile > /dev/null
curl -s -b /tmp/cj -H 'Content-Type: application/json' -d '{"item":"laptop","cost":"3500"}' \
  http://127.0.0.1:8080/api/afford
```

```json
{"verdict":"OVER_BUDGET","workings":"available 500.00 - before payday 0.00 - cost 3500.00 = -3000.00
 | 4 days to payday | -750.00 a day","reasons":["This puts you RM 3,000.00 short before payday."]}
```

> The verdict is a ladder with six ranks, written in Java; the AI can rephrase it and never change it.

## 2 · Trust (60 s)

**Two-factor** — Me → Settings → **Two-factor login → Set up**; add the key to any authenticator app, type
the 6 digits, **Turn on**. Eight recovery codes are shown once. Log out and back in: the password alone is
refused, password + code works, and one recovery code works once.

**The history chain** — every change is written to `audit.txt` as a SHA-256 chain with an anchor file.
Tamper with one character and the book says so:

```sh
sed -i '' '$ s/.$/f/' data/audit.txt        # flip one character of the last line
curl -s -b /tmp/cj http://127.0.0.1:8080/api/audit
```

```json
{"ok":false,"message":"BROKEN at line 4: the line was edited after it was written.","entries":3}
```

Settings → **Check history chain** shows the same thing in the book, in berry-red.

## 3 · Take the numbers away (30 s)

**CSV for the month** — Me → **CSV**, or:

```sh
curl -s -b /tmp/cj "http://127.0.0.1:8080/api/export?month=2026-11" | head -3
```

```
Date,Type,Description,Category,Amount (RM),Source,ID
2026-11-21,Expense,"Lunch, with Ali",Food,-12.50,manual,E00001
```

**A verified copy of the whole book:**

```sh
java -Dledger.data=data -cp out/classes catatlah.Main --export /tmp/copy
java -Dledger.data=data -cp out/classes catatlah.Main --verify-export /tmp/copy
```

```
OK      users.txt
...
Export verified: 8 files match the manifest.
```

Append one row to `/tmp/copy/entries.txt`, verify again: `CHANGED entries.txt`, exit code 1.

**Put it back** (stop `./run.sh` first — a restore refuses a folder a running book holds):

```sh
java -cp out/classes catatlah.Main --restore /tmp/copy --force
```

`Restored 9 files …`; run `--verify-export` on a fresh export of the restored book and the root hash is the
same one, byte for byte.

## 4 · What is behind it (20 s)

- `sh build.sh` — **208 tests**, no libraries, `-Xlint:all -Werror`, JDK only.
- `docs/IMPACT_LOG.md` — fifteen sessions, 45 findings, each with a before/after number taken from the
  previous commit.
- `docs/PERFORMANCE.md` — p50/p95 for the routes a student uses.
- No database, no framework, no build step for the front end: `data/*.txt` and one jar.

If the AI key is configured, the Companion answers in words and suggests entries that the student must
confirm; with no key the same answers come from the ledger's own rules, which is what the demo shows.
