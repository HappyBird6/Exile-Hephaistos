// CRC-32 detects damaged files even where Web Crypto is unavailable.
// The file's own checksum grants no trust: the full import schema and bounds still apply.
const crcTable = Uint32Array.from({ length: 256 }, (_, byte) => {
  let crc = byte
  for (let bit = 0; bit < 8; bit++)
    crc = (crc >>> 1) ^ (crc & 1 ? 0xedb88320 : 0)
  return crc
})
export function crc32(bytes: Uint8Array, previous = 0) {
  let crc = previous ^ 0xffffffff
  for (const byte of bytes) crc = (crc >>> 8) ^ crcTable[(crc ^ byte) & 0xff]!
  return (crc ^ 0xffffffff) >>> 0
}
