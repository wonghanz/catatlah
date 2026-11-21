# Measured performance

Run: `java -cp out/classes catatlah.Main --bench` (or `java -jar out/catatlah.jar --bench`).
It seeds a book with **500 entries**, restarts the app on that book, starts the real HTTP server and sends
**120 requests** to each route on `127.0.0.1`. Numbers below are from this machine — macOS, Apple silicon,
`Java HotSpot(TM) 64-Bit Server VM 27.0.1`, zero JVM flags — and two consecutive runs agreed within noise.

| Route | p50 | p95 | max |
|---|---|---|---|
| `GET /api/home` | 0.67 ms | 1.65 ms | 6.30 ms |
| `GET /api/entries` | 0.92 ms | 1.69 ms | 2.25 ms |
| `GET /api/entries?q=Item 4` | 0.50 ms | 1.00 ms | 2.51 ms |
| `GET /api/owed` | 0.18 ms | 0.49 ms | 0.69 ms |
| `GET /api/profile` | 0.18 ms | 0.59 ms | 2.40 ms |
| `POST /api/entries/parse` | 0.24 ms | 0.65 ms | 2.80 ms |
| `POST /api/companion` (AI off) | 0.64 ms | 1.41 ms | 3.66 ms |
| `GET /api/status` | 0.12 ms | 0.30 ms | 0.52 ms |

Startup and the cost of writing:

| What | Time |
|---|---|
| Open a 500-row book and start the HTTP server (restart) | **≈ 30 ms** |
| Seed 500 entries, one save per entry | ≈ 900 ms (≈ 1.8 ms per save) |

## How to read this

- **The numbers are server time, not user time.** A real page also pays browser rendering and, for the
  Companion, the model's own latency (seconds). `POST /api/companion` here uses the no-AI fallback, which
  is the path a judge sees without a key.
- **Every save rewrites the six `.txt` tables** (write to `.tmp`, journal, rename). That is why seeding is
  ≈ 1.8 ms per entry and grows with the book: it is the cost of a format a student can open and read. It is
  the reason a save is not done per keystroke but per confirmed change.
- **Reads are linear scans over plain arrays.** At 500 rows everything is well under 2 ms; at 50,000 rows
  the scan would be visible, and that is the point where an index would be worth adding.
- **What is guarded:** `test/catatlah/PerformanceTests.java` re-opens a 500-row book and asserts the start-up
  and 30 `/api/home` requests stay far inside generous bounds (3 s and 200 ms), so an accidental quadratic
  scan or a lock held across a request fails the suite rather than quietly shipping.

## Reproduce

```sh
cd catatlah && sh build.sh
java -cp out/classes catatlah.Main --bench
```
