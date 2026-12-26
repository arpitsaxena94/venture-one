const { app, BrowserWindow, dialog } = require('electron');
const { spawn } = require('child_process');
const path = require('path');
const http = require('http');

const PORT = 8090;
const APP_URL = `http://127.0.0.1:${PORT}`;
let backendProcess = null;
let mainWindow = null;
let isQuitting = false;

function backendJarPath() {
  if (app.isPackaged) {
    return path.join(process.resourcesPath, 'backend', 'venture-one-1.0.0.jar');
  }
  return path.join(__dirname, '..', 'target', 'venture-one-1.0.0.jar');
}

function checkBackend() {
  return new Promise((resolve) => {
    const req = http.get(`${APP_URL}/api/health`, (res) => {
      res.resume();
      resolve(res.statusCode >= 200 && res.statusCode < 500);
    });
    req.setTimeout(1500, () => { req.destroy(); resolve(false); });
    req.on('error', () => resolve(false));
  });
}

async function waitForBackend(timeoutMs = 90000) {
  const started = Date.now();
  while (Date.now() - started < timeoutMs) {
    if (await checkBackend()) return true;
    await new Promise(resolve => setTimeout(resolve, 1000));
  }
  return false;
}

function startBackend() {
  const jar = backendJarPath();
  backendProcess = spawn('java', ['-jar', jar], {
    cwd: path.dirname(jar),
    windowsHide: true,
    stdio: 'ignore',
    env: { ...process.env, PORT: String(PORT) }
  });
  backendProcess.on('error', (err) => {
    console.error('Unable to start Venture One backend:', err);
  });
  backendProcess.on('exit', (code) => {
    if (!isQuitting && code !== 0) console.error('Backend exited with code:', code);
  });
}

async function createWindow() {
  mainWindow = new BrowserWindow({
    width: 1440,
    height: 920,
    minWidth: 1024,
    minHeight: 700,
    show: false,
    autoHideMenuBar: true,
    title: 'VENTURE ONE',
    backgroundColor: '#0b1220',
    webPreferences: {
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true
    }
  });

  mainWindow.once('ready-to-show', () => mainWindow.show());
  mainWindow.on('closed', () => { mainWindow = null; });

  const alreadyRunning = await checkBackend();
  if (!alreadyRunning) startBackend();

  const ready = alreadyRunning || await waitForBackend();
  if (ready) {
    await mainWindow.loadURL(APP_URL);
  } else {
    await dialog.showMessageBox(mainWindow, {
      type: 'error',
      title: 'VENTURE ONE backend not available',
      message: 'VENTURE ONE server could not be started.',
      detail: 'Check that Java 17 and MySQL 8 are installed and running. Also confirm that port 8090 is free.'
    });
    app.quit();
  }
}

app.whenReady().then(createWindow);

app.on('activate', () => {
  if (BrowserWindow.getAllWindows().length === 0) createWindow();
});

app.on('before-quit', () => {
  isQuitting = true;
  if (backendProcess && !backendProcess.killed) backendProcess.kill();
});

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') app.quit();
});
