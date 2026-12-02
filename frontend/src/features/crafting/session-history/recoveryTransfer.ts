import { accountScope } from '../../account/auth'
import { scopedStorage } from '../../account/storageScope'
import { validStoredFilm, type Film } from '../workbenchHistory'
import {
  decodeDocument,
  documentFor,
  saveBlob,
  transferLimit,
  type SessionDocument,
} from './transfer'

// A receipt contains no item data. Size is checked before reading a large file,
// and only the SHA-256 of its exact exported bytes can authorize local recovery.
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

export async function exportRecoverySession(film: Film, owner: string | null) {
  checkOwner(owner)
  if (!validStoredFilm(film)) throw Error('invalid')
  const bytes = new TextEncoder().encode(JSON.stringify(documentFor(film)))
  let receipt = false
  try {
    const digest = await fingerprint(bytes.buffer)
    checkOwner(owner)
    const storage = scopedStorage(localStorage, owner)
    const key = receiptKey(bytes.byteLength)
    // Independent digest keys preserve simultaneous exports of the same size in other tabs.
    storage.setItem(key + ':' + digest, '1')
    storage.setItem(key, '1')
    receipt = true
  } catch {
    // Recovery must remain exportable during storage failures.
  }
  checkOwner(owner)
  saveBlob(new Blob([bytes], { type: 'application/json' }), 'session.json')
  return receipt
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
