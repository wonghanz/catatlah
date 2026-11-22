![Ruled paper divider](assets/ruled-divider.svg)

# Demo Script & Verification Evidence

## 1. Three-Minute Live Judging Script

1. **Cover & One-Tap Test Book (20s)**
   - Open `http://127.0.0.1:8080` (`java -cp out/classes catatlah.Main`).
   - Click **Test account · test / 12345678** and watch the leather cover swing open smoothly into the cream ruled-paper Today page.
2. **Smart Capture & Receipt Check (45s)**
   - Open **Write** and type `"lunch RM 1,234.50 nasi lemak"`: show that `1,234.50` is kept in full (not `1.00`), categorised as `Food`, and requires confirmation before saving.
   - Paste a Malaysian receipt with `SERVICE CHARGE 10%` and `SST 6%` into **Receipt**: show `OCR_CONFIRMED`.
3. **Purchase Verdict Ladder (30s)**
   - Open **Afford**, enter `"Laptop RM 3500"`, and show the arithmetic breakdown (`M = A - O - C`), including upcoming BNPL instalments and exact rank (`OVER_BUDGET`).
4. **Guarded AI Companion, Streaming & Offline Fallback (45s)**
   - Open **Chat**, ask `"How much did I spend this month? Give 4 tips."` → show live streaming with blinking ink cursor, test **Stop** / **Regenerate**, add a **Memo**, and show session persistence via SQLite.
   - Clear `AI_API_KEY` (or toggle network off) → show `AIServiceException` cleanly triggers `ruleChat()` fallback and logs every reply to `data/ai_log.txt`.
5. **Trust, Export & `--console` Scanner Menu (40s)**
   - In **Me**, generate and download a `.txt` monthly report (`data/reports/`), export CSV, and verify the SHA-256 `audit.txt` chain in Settings.
   - Run `java -jar out/catatlah.jar --console` in terminal to show the exact same features through the WIX1002 `Scanner` menu.

---

## 2. Measured Performance (`Main --bench`)

Measured on a seeded **500-entry** book (`120` requests per route on `127.0.0.1`, recorded in `docs/PERFORMANCE.md`):

| Operation / Route | p50 | p95 | Notes |
|---|---|---|---|
| **App Restart & Load 500 Rows** | **~30 ms** | — | Plain array scan + `audit.txt` verification |
| `GET /api/home` | 0.67 ms | 1.65 ms | Dashboard + safe-to-spend arithmetic |
| `GET /api/entries?q=Item 4` | 0.50 ms | 1.00 ms | Loop search over `LedgerRecord[]` |
| `POST /api/entries/parse` | 0.24 ms | 0.65 ms | Multilingual sentence parser |
| `POST /api/companion` (Rule Fallback) | 0.64 ms | 1.41 ms | Zero-key fallback response |

---

## 3. Verification Summary

- **Compiler Strictness:** Compiled cleanly with `javac --release 17 -Xlint:all -Werror -encoding UTF-8`.
- **Automated Test Suite (`catatlah.TestRunner src`):** **206 passed** across domain math, split-bill property tests (25,000+ cases), receipt OCR parsing, TOTP RFC 6238 2FA vectors, export/restore manifest checks, `ChatStore` SQLite persistence, SSE streaming + `cancel()`, and source-rule scans. *(5 platform-specific checks fail on Windows NTFS due to POSIX `setPosixFilePermissions` calls in `HardeningTests` ×4 and CRLF vs LF line endings in `config.example.txt`.)*
- **Live Browser Verification:** End-to-end verified on `http://127.0.0.1:9000` with `0` console errors across Login, Cover animation, Today, Me Report + `.txt` download, Streaming Chat + Stop + Regenerate, Memos, and reload persistence.
