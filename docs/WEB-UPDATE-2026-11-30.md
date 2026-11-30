# CATATLAH web changelog

30 November 2026

This update covers chapter navigation, the dashboard, the ledger entry and receipt workflow, Ask Your Ledger, the weekly and monthly reports, and local access. The active Java application and browser client are in [catatlah/](../catatlah/). The packaged build for this release is [CATATLAH-Web-Update-2026-11-30.zip](web-validation/CATATLAH-Web-Update-2026-11-30.zip).

## Navigation and dashboard

- Added visible chapter names on mobile and desktop. Chapter links support keyboard navigation, browser back and forward, and reopening the same chapter after a refresh.
- Distinguished the safe daily allowance from a daily shortfall, added an Add entry shortcut, and improved narrow-screen layouts for instalments and money owed.
- Added Bar and Pie views that share a vivid colour for each category. The selected view is remembered after refresh. The pie sweeps clockwise in 700 ms with a quick start and a gradual finish, using the same easing as the bars. Reduced-motion settings show the full chart immediately.

## Ledger entry and receipt workflow

- Editing a sentence, receipt or purchase clears its old preview. Delayed responses cannot replace newer input. Unsaved profile edits stay in place when switching chapters.
- Added receipt photo previews for JPEG, PNG and WebP files up to 20 MB. Users can paste receipt text or enter the details manually. Saving the expense stores a JPEG that its owner can reopen in Ledger. The photo follows edits and undo and is included in ledger backups.

## Ask Your Ledger

- Put guidance and three clickable example questions at the top of Ask, including when reopening a conversation. History now holds conversations and memos. Removed manual compression and show retry when an answer fails.
- Food spending, remaining budget and payments due by payday work offline. Answers show their date range or calculation, with links to the relevant ledger entries or settings. Recognised transactions open in Write for review and confirmation.

## Weekly and monthly reports

- Added My week alongside My month. Each offers Report and Spend Wrap previews, text downloads and CSV export. The panels sit side by side on desktop and stack on phones. Weeks run Monday to Sunday, with the current week counted through today.

## Local access

- Restored the one-click Test account on the login cover. The local cover shows the sample account details after first use. Login and registration forms now use POST to keep submitted credentials out of the URL.

## Verification and delivery

- The feature build passed 218 Java tests and 68 Chrome checks, including a week spanning two months, six weekly and monthly downloads, and reopening a saved receipt photo after refresh.
- Final chart checks at 390 and 1440 pixels confirmed that the bars, slices and legend agree, and that the animation respects reduced motion.
- GitHub checkpoints on `sun-qinrui` were `26b5341` and `2104a6e`. The local build at <http://127.0.0.1:8765/> and [CATATLAH-Web-Update-2026-11-30.zip](web-validation/CATATLAH-Web-Update-2026-11-30.zip) include the subsequent Ask, receipt, reporting and chart upgrades.

## Run the packaged build

Download and fully extract [CATATLAH-Web-Update-2026-11-30.zip](web-validation/CATATLAH-Web-Update-2026-11-30.zip). Install Java 17 or later and enter the extracted `CATATLAH` directory. On Windows, double-click `start-windows.cmd`. On macOS or Linux, run `sh start.sh`. The platform-independent command is `java -jar out/catatlah.jar`. Open <http://127.0.0.1:8765/> and choose **Open the test account**, or register a new account. The app creates its own local `data/` directory.

If port 8765 is busy, change `PORT=8765` to another port in `config.txt`, save, restart the app, and open the new address.
