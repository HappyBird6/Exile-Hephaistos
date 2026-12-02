import { validStoredFilm } from '../workbenchHistory'
import { crc32 } from './backupChecksum'
import { validateDocument, type SessionDocument } from './transfer'

// A single download contains length-prefixed JSON blocks. A running CRC binds their
// order and the final empty block distinguishes a complete file from a truncated one.
export const chunkHeader = 'EXILE-SESSION-BLOCKS/1\n'
const headerSize = 18
const blockLimit = 2_000_000
const tokensPerBlock = 8192
const stringSlice = 16_384
const hex = (n: number) => n.toString(16).padStart(8, '0')
const unsafeKey = (key: string) =>
  key === '__proto__' || key === 'constructor' || key === 'prototype'

// JSON scalars are literal tokens. Arrays of one tag open/close a container;
// ["text", part] continues the next string, including an object key.
export function chunkedBackup(document: SessionDocument) {
  const parts: BlobPart[] = [chunkHeader]
  const encoder = new TextEncoder()
  let checksum = 0
  let tokens: string[] = []
  let units = 0
  function flush() {
    if (!tokens.length) return
    const bytes = encoder.encode('[' + tokens.join(',') + ']')
    checksum = crc32(bytes, checksum)
    parts.push(hex(bytes.length) + ':' + hex(checksum) + '\n', bytes)
    tokens = []
    units = 0
  }
  function emit(token: string) {
    units += token.length + 1
    tokens.push(token)
    // Even three UTF-8 bytes per code unit and one escaped string slice fit blockLimit.
    if (units >= 256_000 || tokens.length === tokensPerBlock) flush()
  }
  function string(value: string) {
    let i = 0
    for (; i + stringSlice < value.length; i += stringSlice) {
      emit(JSON.stringify(['text', value.slice(i, i + stringSlice)]))
    }
    emit(JSON.stringify(value.slice(i)))
  }
  function write(value: unknown, depth: number) {
    if (depth > 32) throw Error('depth')
    if (typeof value === 'string') string(value)
    else if (Array.isArray(value)) {
      emit('["array"]')
      for (const child of value) write(child, depth + 1)
      emit('["end"]')
    } else if (value && typeof value === 'object') {
      emit('["object"]')
      for (const key in value) {
        if (!Object.hasOwn(value, key)) continue
        if (unsafeKey(key)) throw Error('unsafe')
        const child = (value as Record<string, unknown>)[key]
        if (child !== undefined) {
          string(key)
          write(child, depth + 1)
        }
      }
      emit('["end"]')
    } else emit(JSON.stringify(value) ?? 'null')
  }
  write(document, 0)
  flush()
  parts.push('00000000:' + hex(checksum) + '\n')
  return new Blob(parts, { type: 'application/octet-stream' })
}

type Container = { value: unknown[] | Record<string, unknown>; key?: string }
export async function readChunkedDocument(file: File, checkOwner: () => void) {
  const stack: Container[] = []
  let fragments: string[] = []
  let root: unknown
  let checksum = 0
  let offset = chunkHeader.length
  function accept(value: unknown) {
    const parent = stack.at(-1)
    if (!parent) {
      if (root !== undefined) throw Error('invalid')
      root = value
    } else if (Array.isArray(parent.value)) parent.value.push(value)
    else if (parent.key !== undefined) {
      parent.value[parent.key] = value
      delete parent.key
    } else {
      if (
        typeof value !== 'string' ||
        unsafeKey(value) ||
        Object.hasOwn(parent.value, value)
      )
        throw Error('invalid key')
      parent.key = value
    }
  }
  function consume(token: unknown) {
    // At maximum depth the open container can only close.
    if (stack.length > 32 && !(Array.isArray(token) && token[0] === 'end'))
      throw Error('depth')
    if (typeof token === 'string') {
      fragments.push(token)
      accept(fragments.join(''))
      fragments = []
    } else if (
      Array.isArray(token) &&
      token.length === 2 &&
      token[0] === 'text' &&
      typeof token[1] === 'string' &&
      token[1].length > 0
    ) {
      fragments.push(token[1])
    } else {
      if (fragments.length) throw Error('invalid string')
      if (Array.isArray(token)) {
        if (token.length !== 1) throw Error('invalid token')
        if (token[0] === 'end') {
          const parent = stack.pop()
          if (!parent || parent.key !== undefined)
            throw Error('invalid container')
          accept(parent.value)
        } else {
          if (token[0] !== 'array' && token[0] !== 'object')
            throw Error('invalid container')
          stack.push({ value: token[0] === 'array' ? [] : {} })
        }
      } else if (
        token === null ||
        typeof token === 'boolean' ||
        (typeof token === 'number' && Number.isFinite(token))
      )
        accept(token)
      else throw Error('invalid token')
    }
  }
  const decoder = new TextDecoder('utf-8', { fatal: true })
  while (offset + headerSize <= file.size) {
    checkOwner()
    const header = await file.slice(offset, offset + headerSize).text()
    if (!/^[0-9a-f]{8}:[0-9a-f]{8}\n$/.test(header))
      throw Error('invalid block')
    const length = parseInt(header.slice(0, 8), 16)
    const expected = parseInt(header.slice(9, 17), 16)
    offset += headerSize
    if (!length) {
      checkOwner()
      if (
        checksum !== expected ||
        offset !== file.size ||
        stack.length ||
        fragments.length
      )
        throw Error('incomplete')
      validateDocument(root, 'exile-session')
      if (!validStoredFilm(root.film)) throw Error('invalid')
      return root
    }
    if (length > blockLimit || length > file.size - offset) throw Error('size')
    const bytes = new Uint8Array(
      await file.slice(offset, offset + length).arrayBuffer(),
    )
    checksum = crc32(bytes, checksum)
    if (checksum !== expected) throw Error('checksum')
    const tokens: unknown = JSON.parse(decoder.decode(bytes))
    if (
      !Array.isArray(tokens) ||
      !tokens.length ||
      tokens.length > tokensPerBlock
    )
      throw Error('invalid block')
    for (const token of tokens) consume(token)
    offset += length
  }
  throw Error('incomplete')
}
