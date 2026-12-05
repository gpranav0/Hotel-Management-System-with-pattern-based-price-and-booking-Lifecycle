const { spawnSync } = require('node:child_process');
const { mkdirSync } = require('node:fs');
const path = require('node:path');

const output = path.join(__dirname, 'build', 'classes');
const sources = [
  path.join(__dirname, '../../src/main/java'),
  path.join(__dirname, '../src/main/java'),
];

mkdirSync(output, { recursive: true });
const compile = spawnSync('javac', [
  '--release', '17', '-encoding', 'UTF-8', '-d', output,
  '-sourcepath', sources.join(path.delimiter),
  path.join(__dirname, 'java/org/waypoint/ElectronHotel.java'),
], { stdio: 'inherit', windowsHide: true });

if (compile.error) console.error('Install a Java 17 or newer JDK and ensure javac is on PATH.');
process.exitCode = compile.status ?? 1;
