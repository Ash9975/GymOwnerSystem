/**
 * Generates the PWA icon set as real PNGs with zero dependencies.
 *
 * Why this exists: the manifest needs raster icons at 192/512 (and a maskable
 * variant) for Chrome/Android to offer the install prompt. Handing us a design
 * file was not an option, so the artwork — a lime barbell on charcoal — is
 * drawn procedurally here.
 *
 * Run: node scripts/generate-icons.mjs
 */
import { deflateSync } from 'node:zlib';
import { mkdirSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const OUT = join(dirname(fileURLToPath(import.meta.url)), '..', 'public', 'icons');
const CHARCOAL = [18, 18, 18, 255]; // #121212 — matches --background
const LIME = [198, 255, 0, 255]; // #C6FF00 — matches --primary

// --- PNG encoding ---------------------------------------------------------

const CRC_TABLE = Array.from({ length: 256 }, (_, n) => {
  let c = n;
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  return c >>> 0;
});

const crc32 = (buf) => {
  let c = 0xffffffff;
  for (const byte of buf) c = CRC_TABLE[(c ^ byte) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
};

const chunk = (type, data) => {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length);
  const body = Buffer.concat([Buffer.from(type, 'ascii'), data]);
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(crc32(body));
  return Buffer.concat([len, body, crc]);
};

/** @param {Uint8Array} rgba @param {number} size */
const encodePng = (rgba, size) => {
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(size, 0); // width
  ihdr.writeUInt32BE(size, 4); // height
  ihdr[8] = 8; // bit depth
  ihdr[9] = 6; // colour type: RGBA
  // compression, filter, interlace all 0

  // Each scanline is prefixed with filter type 0 (None).
  const raw = Buffer.alloc(size * (size * 4 + 1));
  for (let y = 0; y < size; y++) {
    raw[y * (size * 4 + 1)] = 0;
    rgba.copy
      ? rgba.copy(raw, y * (size * 4 + 1) + 1, y * size * 4, (y + 1) * size * 4)
      : raw.set(rgba.subarray(y * size * 4, (y + 1) * size * 4), y * (size * 4) + 1);
  }

  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', ihdr),
    chunk('IDAT', deflateSync(raw, { level: 9 })),
    chunk('IEND', Buffer.alloc(0)),
  ]);
};

// --- Drawing --------------------------------------------------------------

/** @param {number} size */
const drawIcon = (size) => {
  const px = Buffer.alloc(size * size * 4);
  const scale = size / 512;

  const fill = (x, y, w, h, colour) => {
    const x0 = Math.round(x * scale);
    const y0 = Math.round(y * scale);
    const x1 = Math.round((x + w) * scale);
    const y1 = Math.round((y + h) * scale);
    for (let yy = Math.max(0, y0); yy < Math.min(size, y1); yy++) {
      for (let xx = Math.max(0, x0); xx < Math.min(size, x1); xx++) {
        const i = (yy * size + xx) * 4;
        px[i] = colour[0];
        px[i + 1] = colour[1];
        px[i + 2] = colour[2];
        px[i + 3] = colour[3];
      }
    }
  };

  // Full-bleed charcoal base.
  fill(0, 0, 512, 512, CHARCOAL);

  // Barbell, centred. Coordinates authored in a 512 grid, then scaled.
  // A slim bar with an inner and outer plate on each side reads clearly even
  // at 192px, which is what the launcher actually renders.
  fill(150, 244, 212, 24, LIME); // bar
  fill(130, 214, 24, 84, LIME); // inner plate, left
  fill(358, 214, 24, 84, LIME); // inner plate, right
  fill(104, 234, 26, 44, LIME); // outer plate, left
  fill(382, 234, 26, 44, LIME); // outer plate, right

  return encodePng(px, size);
};

/** Maskable icons get cropped ~10% at the corners, so the art shrinks inward. */
const drawMaskable = (size) => {
  const px = Buffer.alloc(size * size * 4);
  const scale = (size / 512) * 0.72; // 72% keeps the barbell inside the safe zone

  const fill = (x, y, w, h, colour) => {
    const offset = (size - 512 * scale) / 2;
    const x0 = Math.round(offset + x * scale);
    const y0 = Math.round(offset + y * scale);
    const x1 = Math.round(offset + (x + w) * scale);
    const y1 = Math.round(offset + (y + h) * scale);
    for (let yy = Math.max(0, y0); yy < Math.min(size, y1); yy++) {
      for (let xx = Math.max(0, x0); xx < Math.min(size, x1); xx++) {
        const i = (yy * size + xx) * 4;
        px[i] = colour[0];
        px[i + 1] = colour[1];
        px[i + 2] = colour[2];
        px[i + 3] = colour[3];
      }
    }
  };

  fill(0, 0, 512, 512, CHARCOAL);
  fill(150, 244, 212, 24, LIME);
  fill(130, 214, 24, 84, LIME);
  fill(358, 214, 24, 84, LIME);
  fill(104, 234, 26, 44, LIME);
  fill(382, 234, 26, 44, LIME);

  return encodePng(px, size);
};

// --- Emit -----------------------------------------------------------------

mkdirSync(OUT, { recursive: true });

const targets = [
  ['icon-192.png', drawIcon(192)],
  ['icon-512.png', drawIcon(512)],
  ['icon-maskable-512.png', drawMaskable(512)],
  ['apple-touch-icon.png', drawIcon(180)], // iOS home-screen icon
];

for (const [name, bytes] of targets) {
  writeFileSync(join(OUT, name), bytes);
  console.log(`wrote public/icons/${name} (${bytes.length} bytes)`);
}
