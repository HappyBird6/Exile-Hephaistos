import { crc32 } from './backupChecksum'
import {
  chunkHeader,
  readChunkedDocument,
  chunkedBackup,
} from './chunkedBackup'
import { accountScope } from '../../account/auth'
import { scopedStorage } from '../../account/storageScope'
import { validStoredFilm, type Film } from '../workbenchHistory'
import {
  validateDocument,
  fitsInlineExport,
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

function backupChecksum(document: SessionDocument) {
  return crc32(new TextEncoder().encode(JSON.stringify(document)))
    .toString(16)
    .padStart(8, '0')
}

export function exportRecoverySession(film: Film, owner: string | null) {
  checkOwner(owner)
  if (!fitsInlineExport(film)) {
    const document: SessionDocument = {
      format: 'exile-session',
      version: 1,
      exportedAt: new Date().toISOString(),
      film,
    }
    validateDocument(document, document.format)
    if (!validStoredFilm(film)) throw Error('invalid')
    saveBlob(chunkedBackup(document), 'session.ehbackup')
    return
  }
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
  if ((await file.slice(0, chunkHeader.length).text()) === chunkHeader) {
    const document = await readChunkedDocument(file, () => checkOwner(owner))
    return { document, recovery: true }
  }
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
    validateDocument(document, 'exile-session')
    if (!validStoredFilm(document.film)) throw Error('invalid')
    return { document, recovery: true }
  }
  if (file.size > transferLimit) throw Error('size')
  const raw = await file.text()
  checkOwner(owner)
  return { document: decodeDocument(raw), recovery: false }
}
