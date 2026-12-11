import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach, beforeEach, vi } from 'vitest'
import { fixtureFetch } from './craftingFixtures'
import { setLocale } from '../i18n/i18n'

beforeEach(() => {
  // Existing behavior tests assert the English UI; locale behavior has its own suite.
  setLocale('en')
  // SPA navigation persists in jsdom across tests; each case starts at the workbench.
  window.history.replaceState({}, '', '/')
  vi.stubGlobal('fetch', fixtureFetch)
  window.localStorage.removeItem('hephaistos.workbench.films.v1')
  for (const key of [
    'start',
    'goal',
    'run',
    'workspace',
    'support-test-start',
    'support-test-tier-start',
    'support-test-flat-goal',
    'support-test-tier-goal',
    'support-test-settings-expanded',
  ]) {
    window.localStorage.removeItem(`hephaistos.support.v1:${key}`)
    window.localStorage.removeItem(
      'hephaistos.support.v2:' + JSON.stringify([null, key]),
    )
  }
})
afterEach(() => vi.unstubAllGlobals())

afterEach(cleanup)

// jsdom does not implement the native dialog lifecycle.
HTMLDialogElement.prototype.showModal = function () {
  this.setAttribute('open', '')
}
HTMLDialogElement.prototype.close = function () {
  this.removeAttribute('open')
}
