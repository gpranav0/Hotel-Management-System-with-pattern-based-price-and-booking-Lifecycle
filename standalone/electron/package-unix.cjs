const { packager } = require('@electron/packager');
const { execFileSync } = require('node:child_process');
const { copyFileSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } = require('node:fs');
const { tmpdir } = require('node:os');
const path = require('node:path');
const { name, productName, version, main, devDependencies } = require('./package.json');

const [, , platform, requestedArch] = process.argv;
const architectures = requestedArch ? [requestedArch] : ['x64', 'arm64'];
if (!['linux', 'darwin'].includes(platform) || architectures.some(arch => !['x64', 'arm64'].includes(arch))) {
  throw new Error('Choose the linux or darwin target and optionally specify x64 or arm64.');
}
if (process.platform === 'win32') {
  throw new Error('Run this command on Linux, WSL, or macOS to preserve executable permissions and symbolic links.');
}

async function buildPackages() {
  const staging = mkdtempSync(path.join(tmpdir(), 'hotel-desktop-package-'));
  try {
    const source = path.join(staging, 'app');
    const output = path.join(__dirname, 'dist');
    const executableName = platform === 'linux' ? name : productName;
    mkdirSync(source);
    mkdirSync(output, { recursive: true });
    copyFileSync(path.join(__dirname, main), path.join(source, main));
    writeFileSync(path.join(source, 'package.json'), JSON.stringify({ name, productName, version, main }, null, 2));

    const bundles = await packager({
      dir: source,
      name: productName,
      executableName,
      platform,
      arch: architectures,
      appBundleId: 'com.waypoint.hotelmanagement',
      electronVersion: devDependencies.electron,
      out: path.join(staging, 'packages'),
      asar: true,
      ...(platform === 'darwin' && process.platform === 'darwin' ? { osxSign: { identity: '-' } } : {}),
    });

    for (const bundle of bundles) {
      const arch = path.basename(bundle).split('-').at(-1);
      const target = platform === 'darwin' ? 'mac' : 'linux';
      const archiveName = `hotel-management-${target}-${arch}.tar.gz`;
      const archive = path.join(staging, archiveName);
      const root = platform === 'darwin' ? bundle : path.dirname(bundle);
      const entry = platform === 'darwin' ? productName + '.app' : path.basename(bundle);
      if (platform === 'darwin' && process.platform !== 'darwin' && process.env.RCODESIGN) {
        execFileSync(process.env.RCODESIGN, ['sign', path.join(root, entry)], { stdio: 'inherit' });
      }
      execFileSync('tar', ['-czf', archive, '-C', root, entry], { stdio: 'inherit' });
      const destination = path.join(output, archiveName);
      copyFileSync(archive, destination);
      console.log(destination);
    }
  } finally {
    rmSync(staging, { recursive: true, force: true });
  }
}

buildPackages().catch(error => {
  console.error(error.message);
  process.exitCode = 1;
});
