import { copyFileSync, mkdirSync } from 'node:fs';
import { join } from 'node:path';

const root = join(import.meta.dirname, '..');
const app = join(root, '..', 'app', 'src', 'main', 'resources', 'com', 'birblabs', 'crows', 'app');
const target = join(root, 'public', 'vendor');

mkdirSync(target, { recursive: true });
copyFileSync(join(root, 'node_modules', '@simplewebauthn', 'browser', 'dist', 'bundle', 'index.umd.min.js'), join(target, 'simplewebauthn.js'));
copyFileSync(join(app, 'icon.png'), join(target, 'icon.png'));
for (const font of ['Barlow-Regular.ttf', 'Barlow-SemiBold.ttf', 'BarlowCondensed-ExtraBold.ttf', 'LICENSE.txt']) {
  copyFileSync(join(app, 'fonts', font), join(target, font));
}
