/**
 * Venture One · Google Play Books Partner Center Drive sync
 *
 * Put official Partner Center CSV/TSV exports in the configured Drive folder.
 * Run setupBooksSyncTrigger() once. The trigger checks the folder every 15 min.
 * This is a file-delivery bridge, not a Google Play Books reporting API.
 */
const BOOKS_SYNC = {
  ventureOneBaseUrl: 'https://venture-one.onrender.com',
  driveFolderId: 'PASTE_GOOGLE_DRIVE_FOLDER_ID',
  syncKey: 'PASTE_THE_SAME_32_PLUS_CHARACTER_BOOKS_DRIVE_SYNC_KEY_FROM_RENDER',
  reportType: 'summary' // Change to 'transactions' for transaction exports.
};

function setupBooksSyncTrigger() {
  if (BOOKS_SYNC.driveFolderId.indexOf('PASTE_') === 0 ||
      BOOKS_SYNC.syncKey.indexOf('PASTE_') === 0) {
    throw new Error('Set driveFolderId and syncKey in BOOKS_SYNC before enabling the trigger.');
  }
  ScriptApp.getProjectTriggers()
    .filter(t => t.getHandlerFunction() === 'syncGoogleBooksReports')
    .forEach(t => ScriptApp.deleteTrigger(t));
  ScriptApp.newTrigger('syncGoogleBooksReports').timeBased().everyMinutes(15).create();
  syncGoogleBooksReports();
}

function syncGoogleBooksReports() {
  const folder = DriveApp.getFolderById(BOOKS_SYNC.driveFolderId);
  const files = folder.getFiles();
  const results = [];
  while (files.hasNext()) {
    const file = files.next();
    const name = file.getName();
    if (!/\.(csv|tsv|txt)$/i.test(name)) continue;
    const bytes = file.getBlob().getBytes();
    if (!bytes.length || bytes.length > 10 * 1024 * 1024) {
      results.push({file: name, status: 'skipped: empty or over 10 MB'});
      continue;
    }
    const payload = {
      fileName: name,
      reportType: BOOKS_SYNC.reportType,
      base64Content: Utilities.base64Encode(bytes)
    };
    const response = UrlFetchApp.fetch(
      BOOKS_SYNC.ventureOneBaseUrl.replace(/\/$/, '') + '/api/books/reports/drive-sync',
      {
        method: 'post',
        contentType: 'application/json',
        headers: {'X-Books-Sync-Key': BOOKS_SYNC.syncKey},
        payload: JSON.stringify(payload),
        muteHttpExceptions: true
      }
    );
    const code = response.getResponseCode();
    const body = response.getContentText();
    results.push({file: name, http: code, result: body.slice(0, 500)});
    if (code < 200 || code >= 300) {
      console.error('Books sync failed for ' + name + ': HTTP ' + code + ' ' + body);
    }
  }
  console.log(JSON.stringify(results));
  return results;
}
