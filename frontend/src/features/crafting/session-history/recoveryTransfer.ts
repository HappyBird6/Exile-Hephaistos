import { accountScope } from '../../account/auth'
import { scopedStorage } from '../../account/storageScope'
import { validStoredFilm, type Film } from '../workbenchHistory'
import {
  backupFormat,
  backupLimit,
  parseDocument,
  decodeDocument,
  documentFor,
  saveBlob,
  transferLimit,
  type SessionDocument,
} from './transfer'

// Older versions wrote local receipts for their recovery downloads.
function receiptKey(size: number) {
  return 'hephaistos.session-recovery.v1:' + size
}

async function fingerprint(bytes: ArrayBuffer) {
  const hash = await crypto.subtle.digest('SHA-256', bytes)
  return Array.from(new Uint8Array(hash), (n) =>
    n.toString(16).padStart(2, '0'),
  ).join('')
}

function checkOwner(owner: string | null) {
  if (accountScope() !== owner) throw Error('ACCOUNT_CHANGED')
}

// CRC-32 detects damaged files even where Web Crypto is unavailable.
// The file's own checksum grants no trust: the full import schema and bounds still apply.
const crcTable = Uint32Array.from({ length: 256 }, (_, byte) => {
  let crc = byte
  for (let bit = 0; bit < 8; bit++)
    crc = (crc >>> 1) ^ (crc & 1 ? 0xedb88320 : 0)
  return crc
})
function backupChecksum(document: SessionDocument) {
  let crc = 0xffffffff
  for (const byte of new TextEncoder().encode(JSON.stringify(document))) {
    crc = (crc >>> 8) ^ crcTable[(crc ^ byte) & 0xff]!
  }
  return ((crc ^ 0xffffffff) >>> 0).toString(16).padStart(8, '0')
}

export function exportRecoverySession(film: Film, owner: string | null) {
  checkOwner(owner)
  const document = documentFor(film)
  const raw = JSON.stringify({
    ...document,
    format: backupFormat,
    crc32: backupChecksum(document),
  })
  parseDocument(raw, true)
  checkOwner(owner)
  saveBlob(new Blob([raw], { type: 'application/json' }), 'session.json')
}

async function verifiedBytes(file: File, owner: string | null) {
  try {
    const key = receiptKey(file.size)
    const storage = scopedStorage(localStorage, owner)
    if (storage.getItem(key) !== '1') return null
    const bytes = await file.arrayBuffer()
    const digest = await fingerprint(bytes)
    if (storage.getItem(key + ':' + digest) === '1') return bytes
  } catch {
    // A portable file remains usable when the receipt store or Web Crypto is unavailable.
  }
  return null
}

export async function readSessionFile(file: File, owner: string | null) {
  checkOwner(owner)
  // Our compact backup header lets us reject unrelated large files before loading the payload.
  const prefix = '{"format":"' + backupFormat + '"'
  if (
    file.size <= backupLimit &&
    (await file.slice(0, prefix.length).text()) === prefix
  ) {
    const parsed = parseDocument(await file.text(), true)
    checkOwner(owner)
    if (backupChecksum(parsed.document) !== parsed.digest)
      throw Error('invalid')
    return { document: parsed.document, recovery: true }
  }
  checkOwner(owner)
  const bytes = await verifiedBytes(file, owner)
  checkOwner(owner)
  if (bytes) {
    const document: SessionDocument = JSON.parse(
      new TextDecoder().decode(bytes),
    )
    if (!validStoredFilm(document.film)) throw Error('invalid')
    return { document, recovery: true }
  }
  if (file.size > transferLimit) throw Error('size')
  const raw = await file.text()
  checkOwner(owner)
  return { document: decodeDocument(raw), recovery: false }
}
