import { accountScope } from '../../account/auth'
import { appendFilm } from '../session-history/transfer'
import type { Film } from '../workbenchHistory'
import { IndexedFilmRepository } from './IndexedFilmRepository'

/** Save an owned in-memory recovery against the latest durable checkpoint. */
export async function restoreRecoverySession(film: Film, owner: string | null) {
  if (owner !== accountScope()) throw Error('ACCOUNT_CHANGED')
  const repository = new IndexedFilmRepository(
    localStorage,
    globalThis.indexedDB,
    owner,
  )
  try {
    const history = await repository.load()
    if (owner !== accountScope()) throw Error('ACCOUNT_CHANGED')
    const added = appendFilm(history, film)
    if (added.history !== history) await repository.save(added.history, history)
    return added.id
  } finally {
    await repository.close()
  }
}
