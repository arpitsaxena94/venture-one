# Google Play Books report auto-sync (Venture One)

## What this does
Google Play Books Partner Center does not expose a documented public API for publisher sales/earnings reports. This integration uses a Google Apps Script time trigger to transfer official CSV/TSV exports from a Drive folder into Venture One every 15 minutes. Venture One imports them through the existing parser and deduplicates identical files/transaction IDs.

## 1. Configure Render
Add environment variable:
- `BOOKS_DRIVE_SYNC_KEY`: a random secret of at least 32 characters. Generate one locally, for example with PowerShell:
  `[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(48))`

Do not commit this key or paste it into public issues. Keep it only in Render and the private Apps Script project.

## 2. Create the Drive folder
Create a Google Drive folder such as `Google Play Books Reports`. Download the official sales transaction or sales summary CSV/TSV from Partner Center and place it in this folder. The folder should contain only these report exports.

## 3. Install the Apps Script
Open https://script.google.com, create a private project, paste `scripts/google-play-books-drive-sync.gs`, then set:
- `driveFolderId`: the folder ID from its Drive URL
- `syncKey`: exactly the Render `BOOKS_DRIVE_SYNC_KEY`
- `reportType`: `summary` for summary exports or `transactions` for transaction exports

Run `setupBooksSyncTrigger` once and approve Google Drive + external request permissions. It creates a 15-minute trigger and runs once immediately.

## Notes
- Summary and transaction files are separate report types. Set the matching type before adding files; do not mix types in one folder.
- Identical file contents are skipped by the existing checksum deduplication. Transaction IDs are also deduplicated.
- The integration does not fabricate missing sales, currencies, earnings, or dates.
- This bridge syncs files you place in Drive; it does not log into Partner Center or automatically download reports from Google.
