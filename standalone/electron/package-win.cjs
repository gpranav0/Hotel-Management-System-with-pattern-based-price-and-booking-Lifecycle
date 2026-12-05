const { copyFileSync, cpSync, mkdirSync, writeFileSync } = require('node:fs');
const path = require('node:path');
const electron = require('electron');
const { name, productName, version, main } = require('./package.json');

if (process.platform !== 'win32' || path.basename(electron) !== 'electron.exe') {
  throw new Error('Run this command on Windows with the Windows Electron binary installed.');
}

const output = path.join(__dirname, 'dist', productName);
const bundledApp = path.join(output, 'resources', 'app');
const renamed = new Map([
  ['electron.exe', productName + '.exe'],
  ['electron_wer.dll', productName + '_wer.dll'],
]);
const runtime = path.dirname(electron);
cpSync(runtime, output, { recursive: true, filter: source => !renamed.has(path.basename(source)) });
for (const [source, target] of renamed) {
  copyFileSync(path.join(runtime, source), path.join(output, target));
}

mkdirSync(bundledApp, { recursive: true });
copyFileSync(path.join(__dirname, main), path.join(bundledApp, main));
writeFileSync(path.join(bundledApp, 'package.json'), JSON.stringify({ name, productName, version, main }, null, 2));
console.log(path.join(output, renamed.get('electron.exe')));
