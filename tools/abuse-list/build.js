// Encrypts a plain domain list into abuse/abuse-list.bin, the format read by AbuseList.kt.
// Usage: node tools/abuse-list/build.js <domains.txt> <out.bin>
'use strict';
const fs = require('fs');
const crypto = require('crypto');

const [, , input, output] = process.argv;
if (!input || !output) {
  console.error('usage: node build.js <domains.txt> <out.bin>');
  process.exit(2);
}

const KEY_LABEL = 'omni-abuse-list-v1';
const key = crypto.createHash('sha256').update(KEY_LABEL, 'utf8').digest();

const domains = fs
  .readFileSync(input, 'utf8')
  .split(/\r?\n/)
  .map((line) => line.trim().toLowerCase())
  .filter((line) => line && !line.startsWith('#') && line.includes('.') && !/\s/.test(line));

const plain = Buffer.from(domains.join('\n') + '\n', 'utf8');
const iv = crypto.randomBytes(12);
const cipher = crypto.createCipheriv('aes-256-gcm', key, iv);
const body = Buffer.concat([cipher.update(plain), cipher.final()]);
const tag = cipher.getAuthTag();
fs.writeFileSync(output, Buffer.concat([iv, body, tag]));
console.log(`wrote ${output}: ${domains.length} domains`);
