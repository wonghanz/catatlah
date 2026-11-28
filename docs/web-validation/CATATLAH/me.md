# Page 6 — Me (`view-me`)

## What the student sees

- **Profile form** (`#m-form`) — cash on hand, payday (1–31), monthly
  budget, emergency savings, goal (name / target / saved / deadline), age.
- **First Ink** (`#m-steps`) — "ready to invest?" progression steps.
- Two-factor login controls and the audit-chain status the student can
  re-check ("chain intact", last actions in plain words).

## Controls

| Field | Label | Meaning |
|---|---|---|
| `cash` | Cash RM | money in hand today |
| `payday` | Payday (1–31) | day of month the allowance lands |
| `budget` | Budget RM | monthly spending budget |
| `emergency` | Emergency RM | savings that must not be spent |
| `goalTitle/Target/Saved/By` | Goal | savings goal with deadline |
| `age` | Age | used by First Ink steps |

## Validation checks

- Saving the profile immediately changes the **Safe / day** number on
  Today — the verdict inputs come from this page.
- Two-factor login: TOTP codes computed on the JDK pass the **RFC 6238
  test vectors** (`TwoFactorTests`), recovery codes are single-use.
- Trust chain: `audit.txt` is a SHA-256 chain with an anchor; a cut audit
  tail is detected as BROKEN (test suite + `docs/IMPACT_LOG.md`).
- A save survives a process kill: a real second JVM killed with `-9`
  mid-save replays `commit.txt` on restart (`StorageTests`).
- `HardeningTests` covers the password hashing and rate limits behind the
  login this page sits behind.

## Evidence to capture

1. Set cash RM 300, payday on the 28th → Today's Safe/day updates.
2. TOTP login with an authenticator app; a wrong code is rejected.
3. Audit-chain status line reading "chain intact".
