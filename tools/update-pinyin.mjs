// Run with Node 20+ from the project root when updating the offline index.
// Pass a local pinyin.txt as the first argument for an offline rebuild.
import { createHash } from 'node:crypto'
import { readFileSync, writeFileSync } from 'node:fs'

const revision = '5294a278fbb187bd8fe966b7e83151e0416f22b3' // pinyin-data 0.16.2
const url = 'https://raw.githubusercontent.com/mozillazg/pinyin-data/' + revision + '/pinyin.txt'
const data = process.argv[2] ? readFileSync(process.argv[2], 'utf8') : await (await fetch(url)).text()
const canonical = data.replace(/\r\n/g, '\n')
const digest = createHash('sha256').update(canonical).digest('hex')
if (digest !== '5242bb4fb1efe352a9eeda8276c00cb6a503560f2c4a579382e9e2691e9846dc') {
    throw Error('Unexpected pinyin.txt checksum ' + digest)
}

// Tones do not affect the dial pad. Both u and ü are on key 8.
function keys(reading) {
    const letters = reading.normalize('NFD').replace(/\p{M}/gu, '')
    if (!/^[a-z]+$/.test(letters)) throw Error('Unknown reading ' + reading)
    return letters.replace(/[a-z]/g, c => '22233344455566677778889999'[c.charCodeAt(0) - 97])
}

const groups = new Map()
const seen = new Set()
for (const line of canonical.split('\n')) {
    const entry = line.split('#')[0].trim()
    if (!entry) continue
    const [, code, readings] = /^U\+([0-9A-F]+): (\S+)$/.exec(entry)
    const character = String.fromCodePoint(parseInt(code, 16))
    if (seen.has(character)) throw Error('Repeated code point ' + code)
    seen.add(character)
    const key = [...new Set(readings.split(',').map(keys))].sort().join(',')
    groups.set(key, (groups.get(key) || '') + character)
}

// Share one list of alternatives across characters with identical dial pad spellings.
const lines = [...groups.keys()].sort().map(k => k + ' ' + groups.get(k))
writeFileSync('app/src/main/resources/pinyin/keys.txt', lines.join('\n') + '\n')
console.log(seen.size + ' characters in ' + groups.size + ' groups')
