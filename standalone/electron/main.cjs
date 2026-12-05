const { app, BrowserWindow, dialog, ipcMain, Menu } = require('electron');
const { execFile } = require('node:child_process');
const path = require('node:path');
const { pathToFileURL } = require('node:url');

const index = path.join(__dirname, 'index.html');
const offline = !app.isPackaged && process.argv.includes('--offline');
const website = new URL(process.env.HOTEL_WEB_URL || 'https://hotel-management-system-with-pattern.onrender.com/');
if (website.protocol !== 'https:' &&
    !(website.protocol === 'http:' && ['localhost', '127.0.0.1', '[::1]'].includes(website.hostname))) {
  throw new Error('The website URL must use HTTPS, or HTTP on this computer for local development.');
}
if (website.username || website.password) throw new Error('The website URL must not include credentials.');
const dataFile = process.env.HOTEL_DESKTOP_DATA
  ? path.resolve(process.env.HOTEL_DESKTOP_DATA)
  : path.join(__dirname, '../../data/hotel.bin');
let pending = Promise.resolve();

function runHotel(command, fields) {
  return new Promise((resolve) => {
    const child = execFile('java', [
      '-cp', path.join(__dirname, 'build', 'classes'), 'org.waypoint.ElectronHotel', dataFile,
    ], { windowsHide: true, timeout: 30000, maxBuffer: 16 * 1024 * 1024 }, (error, stdout) => {
      if (error) {
        const message = error.code === 'ENOENT'
          ? 'Java is required. Install Java 17 or newer and put java on PATH.'
          : 'The local hotel process stopped. Restart the app and check the records before retrying.';
        console.error(error.message);
        resolve({ error: message });
        return;
      }
      // Each row contains tab-separated Base64 fields, including empty fields and multiline text.
      const lines = stdout.replace(/\r?\n$/, '').split(/\r?\n/);
      const status = lines.shift();
      const rows = lines.map(line => line.split('\t').map(value => Buffer.from(value, 'base64').toString('utf8')));
      if (status === 'ok') resolve({ rows });
      else resolve({ error: rows[0]?.[0] || 'The hotel action did not return a result.' });
    });
    child.stdin.on('error', () => {}); // The execFile callback reports a failed process.
    child.stdin.end([command, ...fields.map(value => Buffer.from(value, 'utf8').toString('base64'))].join('\n'));
  });
}

function openWindow() {
  const window = new BrowserWindow({
    title: 'Hotel Management',
    width: 1200,
    height: 820,
    minWidth: 760,
    minHeight: 590,
    backgroundColor: '#f6f7f4',
    webPreferences: {
      ...(offline ? { preload: path.join(__dirname, 'preload.cjs') } : { partition: 'persist:hotel-web' }),
      contextIsolation: true,
      sandbox: true,
      nodeIntegration: false,
    },
  });
  const contents = window.webContents;
  contents.session.setPermissionCheckHandler(() => false);
  contents.session.setPermissionRequestHandler((_contents, _permission, callback) => callback(false));
  function restrictNavigation(event) {
    if (offline || URL.parse(event.url)?.origin !== website.origin) event.preventDefault();
  }
  contents.on('will-frame-navigate', restrictNavigation);
  contents.on('will-redirect', restrictNavigation);
  contents.setWindowOpenHandler(() => ({ action: 'deny' }));
  if (offline) {
    window.loadFile(index).catch(error => console.error(error.message));
  } else {
    openWebsite(window).catch(error => console.error(error.message));
  }
}

async function openWebsite(window) {
  while (!window.isDestroyed()) {
    try {
      await window.loadURL(website.href);
      return;
    } catch (error) {
      if (window.isDestroyed()) return;
      console.error(error.message);
      const { response } = await dialog.showMessageBox(window, {
        type: 'warning',
        title: 'Hotel Management',
        message: 'Could not connect to the hotel website.',
        detail: 'Check your internet connection and try again.',
        buttons: ['Retry', 'Close'],
        defaultId: 0,
        cancelId: 1,
      });
      if (response === 1 && !window.isDestroyed()) {
        window.close();
        return;
      }
    }
  }
}

if (!app.requestSingleInstanceLock()) {
  app.quit();
} else {
  app.on('second-instance', () => {
    const window = BrowserWindow.getAllWindows()[0];
    if (window?.isMinimized()) window.restore();
    window?.focus();
  });
  app.whenReady().then(() => {
    Menu.setApplicationMenu(null);
    if (offline) {
      ipcMain.handle('hotel:run', (event, command, fields) => {
        if (event.senderFrame?.url !== pathToFileURL(index).href ||
            typeof command !== 'string' || !/^[a-z-]{1,24}$/.test(command) ||
            !Array.isArray(fields) || fields.length > 8 ||
            fields.some(field => typeof field !== 'string' || field.length > 1000)) {
          return { error: 'Invalid hotel request.' };
        }
        // One local operation at a time keeps navigation and writes from competing for the file lock.
        const operation = pending.then(() => runHotel(command, fields));
        pending = operation.catch(error => console.error(error.message));
        return operation;
      });
    }
    openWindow();
    app.on('activate', () => {
      if (BrowserWindow.getAllWindows().length === 0) openWindow();
    });
  });
  app.on('window-all-closed', () => {
    if (process.platform !== 'darwin') app.quit();
  });
}
