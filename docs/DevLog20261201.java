/**
 * CATATLAH development log — 2026-12-01 (defence readiness pass).
 *
 * Written as a Java file so it lives beside the code it describes; every fact
 * below was double-checked against the actual commits and test output.
 *
 * Branch: sun-qinrui        Repository: github.com/wonghanz/catatlah
 */

public class DevLog20261201 {

    /** What today was for: a full reviewer-style acceptance check of the work, then fixing what it found. */
    static final String GOAL =
        "Verify that the CATATLAH book runs end to end, find any defect a judge "
      + "would find, fix it, and leave the sun-qinrui branch in a submittable state.";

    // ---------------------------------------------------------------- morning

    /** Acceptance review of the code as pushed to GitHub (branch sun-qinrui). */
    static final String[] REVIEW = {
        "Cloned the branch fresh into a scratch directory and built it with build.sh: "
            + "compiles with zero warnings under -Xlint:all -Werror.",
        "Ran the full suite: 233 tests passed, 0 failed (unit, end-to-end, web, "
            + "persistence, and hackathon rule self-checks).",
        "Started the server and exercised the API by hand: login, entry add, sentence "
            + "capture, split preview and save, owed money, reports, audit chain.",
        "Drove the web UI in a real browser: cover, login, Today page, Write flow, "
            + "Ledger filters and search.",
        "Security spot checks: path traversal refused (404), session cookie carries "
            + "HttpOnly + SameSite=Strict, wrong password gives 401, per-user data "
            + "isolation holds, config.txt and .env stay out of git.",
        "Durability: killed the server process and restarted; every .txt table came "
            + "back intact and the audit chain still verified."
    };

    // ---------------------------------------------------------------- findings

    /** One real bug found, plus the reasoning that made it invisible to the suite. */
    static final String BUG =
        "The Ledger page's category filter never filtered. The front end sent a "
      + "category parameter, but /api/entries only read q, from and to, so the "
      + "parameter was silently dropped and every entry stayed visible.";

    /** Why 233 tests missed it: no web test covered choosing a category and counting rows. */
    static final String TEST_GAP =
        "The suite had no path asserting that picking a category changes the row count. "
      + "A test blind spot, not a framework failure.";

    // ---------------------------------------------------------------- fixes

    /** Commit 8b8af52 — the filter fix, with tests at both levels. */
    static final String[] FIX_FILTER = {
        "Ledger.search gained an exact-category parameter; income has no category, "
            + "so an exact filter never matches an income row.",
        "StudentApi.entries now reads, validates and passes the category query "
            + "parameter; an unknown category answers 400.",
        "Companion.isCategory validates without matchCategory's silent 'Other' fallback.",
        "Call sites across seven source files (reports, CSV, console menu, answers) "
            + "updated to the new signature; ten files changed in total, 59 insertions, "
            + "24 deletions.",
        "Tests added: CoreTests covers exact-category matching; WebTests covers the "
            + "endpoint's filtered count, row contents and the 400 on an unknown category.",
        "First build with the fix had 14 failures — the empty-category case filtered "
            + "everything out. The suite caught my own bug the same way it should have "
            + "caught the original one; corrected and re-run: 234 passed, 0 failed.",
        "Verified in the browser: Food lists only Food rows, Transport only Transport, "
            + "reset restores the full list."
    };

    /** Commit 45b5f99 — the ink animation on the first Today view. */
    static final String[] FIX_INK = {
        "Symptom: the handwritten-ink headline animation never played on the first "
            + "open; it only appeared when the Today chapter was re-opened later.",
        "Root cause: openBook called go(currentChapter()) while the cover was still "
            + "opening, so the animation ran to completion behind the cover and the "
            + "reader only ever saw the settled text.",
        "Fix one: openBook now loads the chapter after the cover animation finishes, "
            + "so the first line is written in front of the reader.",
        "Fix two: writeInk used to give up on animation when the element was not yet "
            + "measurable mid-layout; it now waits one layout pass and retries instead "
            + "of settling for plain text.",
        "Suite after the change: 234 passed, 0 failed.",
        "Browser verification caught an environment lesson: an occluded browser pane "
            + "pauses CSS animations and requestAnimationFrame, which makes animations "
            + "look frozen under automation even when the logic is correct. Rendered "
            + "frames confirmed the animation progresses character by character."
    };

    /** Repository housekeeping done after the fixes. */
    static final String[] HOUSEKEEPING = {
        "The local working copy had diverged from the pushed history (the branch had "
            + "been force-updated) and carried 27 uncommitted files. Those changes were "
            + "backed up to a git stash, the branch was reset to the pushed tip, and the "
            + "origin remote was repointed from a stale local path to GitHub itself.",
        "A judge-style review of the synced tree: fresh build, full suite, manual API "
            + "and browser passes, then fixes pushed."
    };

    // ---------------------------------------------------------------- state

    /** Where the branch stands at the end of the day. */
    static final String HEAD = "45b5f99";
    static final String PREVIOUS = "8b8af52";
    static final int TESTS_PASSING = 234;
    static final int TESTS_FAILING = 0;

    /** What remains before the defence, none of it blocking a working demo. */
    static final String[] NEXT = {
        "Rehearse the demo against a live AI key if the Ask chapter is to be shown "
            + "streaming; without a key the app correctly falls back to rule answers.",
        "Add web tests for the date-range and entry-type filters, the same blind spot "
            + "the category filter fell through."
    };

    /** One line a teammate could read instead of this whole file. */
    static final String TLDR =
        "Reviewed the branch end to end, found and fixed a dead category filter "
      + "(8b8af52) and a first-open ink animation that played behind the cover "
      + "(45b5f99), tests at 234/234 green, sun-qinrui ready to submit.";
}
