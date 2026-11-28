# CATATLAH — Web Validation

Validation evidence for the six student-facing pages of the CATATLAH web book
(`web/index.html`, driven by `web/js/app.js` and served by the Java process).

| # | Page | View id | Purpose |
|---|------|---------|---------|
| 1 | Today | `view-today` | Safe-per-day, month spend, next due, categories, latest entries |
| 2 | Write | `view-write` | One-sentence capture, manual form, receipt paste reader |
| 3 | Afford | `view-decide` ("Afford it?") | Can-I-afford-this verdict and bill split |
| 4 | Owed | `view-owed` | Owed-to-me list, reminders, instalment plans |
| 5 | Chat | `view-chat` | Companion chat, memos, memory compression, usage cap |
| 6 | Me | `view-me` | Cash/payday/budget profile, goal tracking, First Ink steps |

## How to reproduce

```sh
cd catatlah && sh build.sh
java -cp out/classes catatlah.Main
# open http://localhost:8080 (or the port the server prints)
```

Every page in this folder states what the page must show, the controls it
exposes, and the checks drawn from `catatlah/test/catatlah/PageTests.java`,
`WebTests.java` and `HardeningTests.java`.
