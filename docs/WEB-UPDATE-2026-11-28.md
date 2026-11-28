# CATATLAH web update

28 November 2026

This update covers the local web assessment, the fixes and design revisions that followed, and the materials prepared for a second person to test the application. The active Java application and browser client are in [catatlah/](../catatlah/).

## Changes in order

| Stage | What changed | What was checked |
| --- | --- | --- |
| Local deployment and baseline assessment | Identified the inner CATATLAH app as the service on port 8765. Made its build and run scripts executable, prepared a local deployment archive, and used separate ledger data for write tests. | The initial Java run passed 211 tests. Browser testing covered all seven chapters and identified duplicate split saves, a truncated recovery-code field, an exception on Me, and incorrect field visibility after recording income. |
| Functional fixes | Split saves get a draft identifier and a stored receipt. Retries return the original result, and the expense and receivables are saved together. Login accepts the complete recovery code. Me loads the profile, reports, First Ink, and audit areas independently. The Write form applies the same field-visibility rules on entry, type changes, and reset. Desktop navigation labels remain visible. | The next run passed 212 Java tests and 27 Chrome checks. Four parallel submissions of the same split created one expense and two receivables. Write failure, restart, and separate drafts with equal amounts were also checked. |
| Chapter navigation and note spacing | The active chapter marker now slides on a straight path, with eased acceleration and deceleration, and starts a reversal from its current visual position. The sticky note uses tighter line spacing. Both support the system's reduced-motion preference where animation is involved. | Checked adjacent, distant, and mid-flight reverse transitions at desktop and mobile widths. Verified the illustrated summary at 1440, 390, and 320 pixels. |
| Handwriting, budget, and receipts | The pen follows each text line's baseline and lifts between lines. The Today note leads with the remaining budget or overspend. Safe / day shows the date and arithmetic behind its estimate. A saved split opens the exact expense or receivable from its receipt. | A three-person RM 30 split gave three receipt links to the RM 10 expense and the two RM 10 receivables. |
| First sign-in and reading pace | The tour opens on the current chapter and no longer triggers a second Today load during sign-in. A stale authentication response cannot return a newly signed-in user to the cover. The pen advances at 95 CSS pixels per second with a 240 ms pause between lines. | Pointer motion produced zero additional document requests. The sample long note took about 7.7 seconds at desktop width and 7.9 seconds at mobile width. |
| Monetary input | Format monetary input to two decimal places on blur or submission and round additional decimal digits half up in whole sen. Applied the same rules to manual amounts, sentence and receipt parsing, and CSV output. | 213 Java tests and 27 Chrome checks passed. Boundary cases included 1.005 → 1.01 and 9.995 → 10.00. Saving a goal of 3000.005 and refreshing retained 3000.01. |
| End-to-end interface review | Clarified the sample-ledger entry point and the Today hierarchy. Added dated and typed Ledger filters, amount sorting and a reset, and kept newer same-day entries first. Choosing a split payer uses names and invalidates an outdated preview. Repayment and instalment dialogs distinguish payment, linked accounting, and cancellation. Signing out clears unsaved drafts. The tour manages keyboard focus and returns it to the initiating control. | 215 Java tests and 27 Chrome checks passed. Cancellation and Escape sent no payment request. Handling of delayed split results, filtering, keyboard navigation, and account switching was checked. |
| My month | Put the month picker above three aligned actions. Report is the primary action, Wrap provides the monthly overview, and CSV downloads transaction data. At 360 px and below, the buttons keep their labels and omit decorative icons. | Checked 320, 390, 768, and 1440 px widths. Six downloads across October and November were checked. Report and Wrap matched their text previews, and each CSV contained its selected month. The same 215-test Java suite passed again. |
| Demo and portable tester | Recorded the sample-ledger workflow for Today, Write, an RM 30 split, its accounting and repayment, and the monthly exports. The first walkthrough used Mandarin narration. The final video has animated English instructions on the left and a quiet instrumental background using the supplied Clavier-Music recording. The portable tester contains the runnable JAR, the current web assets, launchers, and instructions. | The final video is 82.3 seconds. Its 2,469 video samples and their timing matched the verified English recording after the final soundtrack replacement. The tester ZIP was extracted before running the 27 Chrome checks. |

## GitHub branch integration

This update preserves the branch's chapter order and text-based Chat history. The archive export includes both split receipts and Chat sessions, messages and memos. An isolated export, manifest verification, and restore matched all 13 files. The integrated build passed 215 Java tests. The rebuilt tester ZIP passed all 27 Chrome checks after extraction. The month panel was also checked at four viewport widths, with six verified downloads across two months.

## Run the packaged tester

Download and fully extract [CATATLAH-Web-Tester.zip](web-validation/CATATLAH-Web-Tester.zip). Install Java 17 or later and enter the extracted `CATATLAH` directory. On Windows, double-click `start-windows.cmd`. On macOS or Linux, run `sh start.sh`. The platform-independent command is `java -jar out/catatlah.jar`. Open <http://127.0.0.1:8765/> and choose **Explore the sample ledger**, or register a new account. The app creates its own local `data/` directory.

The archive's launch and browser checks ran on macOS. Windows and Linux launch instructions are included for testing on those systems. Browser mobile tests used emulated viewports. Writing tests used a separate ledger, and the Companion was checked in offline mode. The Java figures above refer to successive runs of the same project and are reported individually.

## Deliverables and evidence

- [English walkthrough with the final soundtrack](web-validation/CATATLAH-English-Walkthrough.mp4)
- [Portable web tester](web-validation/CATATLAH-Web-Tester.zip)
- [Local deployment and initial functional acceptance](web-validation/local-deployment-and-acceptance.html)
- [Seven-round optimization log, PDF](web-validation/seven-round-optimization-log.pdf) and [HTML](web-validation/seven-round-optimization-log.html)
- [Interface review and My month layout log, with before-and-after layout diagrams](web-validation/interface-review-and-my-month-layout.pdf)
- [Historical local deployment archive with source and test files](web-validation/CATATLAH-local.zip)

The walkthrough background is *Pachelbel's Canon (Canon in D)* by Clavier-Music. The first 82.3 seconds are used at reduced level. [Recording source](https://pixabay.com/music/modern-classical-pachelbelx27s-canon-canon-in-d-307319/)
