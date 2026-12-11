import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { expect, it, vi } from 'vitest'
import { CraftStart } from './CraftStart'
import { emptyGoal, addStat } from './editor'
import { mockGoalFilterAdapter, fixtureContext } from './mock'
import { AccountBootstrap } from '../../account/AccountBootstrap'
import { accountScope, loadAccount } from '../../account/auth'
import { loadStart } from './savedStart'
import {
  readSupport,
  validGoal,
  saveSupport,
} from '../method-search/supportStorage'
import {
  fixtureFetch,
  initialFixture,
  jsonResponse,
} from '../../../shared/test/craftingFixtures'
import { requestFixture } from '../path-tree/fixtures.test-support'
import { concreteInitial } from '../workbenchApi'
import { AcquisitionRouteResults } from '../method-search/AcquisitionRouteResults'
import type { PathTreeProps } from '../path-tree'

vi.mock('../../account/librarySync', () => ({
  syncLibrary: async () => false,
  browserMergeStatus: async () => ({ needed: false }),
}))
vi.mock('../method-search/AcquisitionRouteResults', () => ({
  AcquisitionRouteResults: vi.fn(({ request }: PathTreeProps) => (
    <output>{request.start.provenance.rulesetIdentity}</output>
  )),
}))
it.each(['valid', 'missing-base', 'invalid-item'])(
  'refreshes catalog safely after reload: %s',
  async (mode) => {
    const initial = {
      ...initialFixture,
      rulesetIdentity: 'current-rules',
      state: {
        ...initialFixture.state,
        baseItemId: 'Metadata/Items/Amulets/FourAmulet9',
      },
    }
    const context = {
      snapshotId: initial.state.snapshotId,
      baseItemId: initial.state.baseItemId,
      itemLevel: 82,
    }
    const goalCatalog = await mockGoalFilterAdapter.catalog(
      fixtureContext,
      new AbortController().signal,
    )
    goalCatalog.stats[0] = {
      ...goalCatalog.stats[0]!,
      statId: 'hephaistos:v1:explicit:base_maximum_life',
      sourceStatIds: ['base_maximum_life'],
    }
    const oldGoal = emptyGoal(context, 'old-catalog')
    addStat(oldGoal.groups[0]!, goalCatalog.stats[0]!)
    oldGoal.general.quality = 20
    saveSupport('support-test-flat-goal', oldGoal)
    const originalItem = concreteInitial(initial)
    if (mode === 'invalid-item') originalItem.snapshotId = 'obsolete-snapshot'
    saveSupport('support-test-start', {
      base: mode === 'missing-base' ? 'removed-base' : 'solar',
      text: 'old starting text',
      item: originalItem,
      rulesetIdentity: 'old-rules',
      abstractQuality40: false,
      abstractQuality: 0,
      editing: true,
      started: false,
      levelEdited: false,
      searchRequest: null,
    })
    saveSupport('run', {
      request: 'old-request',
      job: '11111111-1111-4111-8111-111111111111',
      selected: 0,
      cycles: 100,
      route: [],
    })
    const startRecord = JSON.parse(
      localStorage.getItem(
        'hephaistos.support.v2:[null,"support-test-start"]',
      )!,
    ).data
    const record = localStorage.getItem('hephaistos.support.v2:[null,"run"]')
    const postIdentities: (string | null)[] = []
    vi.stubGlobal(
      'fetch',
      vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
        const url = String(input)
        let value: unknown
        if (url.includes('/registry'))
          value = { workbenchBases: { solar: {} }, entries: [] }
        else if (url.includes('/initial?')) value = initial
        else if (url.includes('/provenance?'))
          value = {
            ...requestFixture().start.provenance,
            rulesetIdentity: initial.rulesetIdentity,
          }
        else if (url.includes('/catalog?'))
          value = {
            version: 1,
            catalogVersion: 'current-catalog',
            context,
            groupTypes: [
              {
                type: 'AND',
                evaluation: 'SUPPORTED',
                probability: 'SUPPORTED',
                reasonCode: null,
              },
            ],
            stats: goalCatalog.stats,
            issues: [],
          }
        else if (url.endsWith('/validate')) {
          postIdentities.push(
            new Headers(init?.headers).get('X-Crafting-Ruleset'),
          )
          const body = JSON.parse(String(init?.body))
          expect(body.goal.catalogVersion).toBe('current-catalog')
          value = {
            version: 1,
            valid: true,
            issues: [],
            capabilities: { evaluation: 'SUPPORTED', probability: 'SUPPORTED' },
          }
        } else throw new Error('Unexpected endpoint: ' + url)
        const response = jsonResponse(value)
        response.headers.set('X-Crafting-Ruleset', initial.rulesetIdentity)
        return response
      }),
    )
    const mount = () =>
      render(
        <QueryClientProvider
          client={
            new QueryClient({ defaultOptions: { queries: { retry: false } } })
          }
        >
          <CraftStart active />
        </QueryClientProvider>,
      )
    const mounted = mount()
    const reload = await screen.findByRole('button', {
      name: 'Refresh catalog',
    })
    await waitFor(() => expect(reload).toBeEnabled())
    expect(
      screen.getByRole('button', { name: 'Start Crafting' }),
    ).toBeDisabled()
    fireEvent.click(reload)
    if (mode !== 'valid') {
      await waitFor(() => expect(reload).toBeEnabled())
      expect(
        screen.getByRole('button', { name: 'Start Crafting' }),
      ).toBeDisabled()
      expect(screen.getAllByRole('alert').length).toBeGreaterThan(0)
      const kept = JSON.parse(
        localStorage.getItem(
          'hephaistos.support.v2:[null,"support-test-start"]',
        )!,
      ).data
      expect(kept.base).toBe(startRecord.base)
      expect(kept.item).toEqual(startRecord.item)
      expect(kept.text).toBe(startRecord.text)
      expect(kept.rulesetIdentity).toBe('old-rules')
      expect(localStorage.getItem('hephaistos.support.v2:[null,"run"]')).toBe(
        record,
      )
      return
    }
    await waitFor(() =>
      expect(
        screen.getByRole('button', { name: 'Start Crafting' }),
      ).toBeEnabled(),
    )
    const retained = JSON.parse(
      localStorage.getItem(
        'hephaistos.support.v2:[null,"support-test-start"]',
      )!,
    ).data
    expect(retained.item).toEqual(concreteInitial(initial))
    expect(retained.text).toBe('old starting text')
    expect(retained.rulesetIdentity).toBe('current-rules')
    mounted.unmount()
    mount()
    expect(localStorage.getItem('hephaistos.support.v2:[null,"run"]')).toBe(
      record,
    )
    await waitFor(() =>
      expect(
        screen.getByRole('button', { name: 'Start Crafting' }),
      ).toBeEnabled(),
    )
    fireEvent.click(screen.getByRole('button', { name: 'Start Crafting' }))
    await waitFor(() => expect(AcquisitionRouteResults).toHaveBeenCalled())
    const created = vi.mocked(AcquisitionRouteResults).mock.lastCall![0].request
    expect(created.start.provenance.rulesetIdentity).toBe('current-rules')
    expect(created.goal.catalogVersion).toBe('current-catalog')
    expect(created.goal.general.quality).toBeNull()
    expect(postIdentities.length).toBeGreaterThan(0)
    expect(
      postIdentities.every((identity) => identity === 'current-rules'),
    ).toBe(true)
    expect(localStorage.getItem('hephaistos.support.v2:[null,"run"]')).toBe(
      record,
    )
  },
)

it('flushes recent item text and a minimum tier to the editing account before cross-tab identity verification completes', async () => {
  localStorage.clear()
  let owner: string | null = 'editor-A'
  let hold = false
  let finish!: () => void
  const context = {
    ...fixtureContext,
    baseItemId: 'Metadata/Items/Amulets/FourAmulet9',
  }
  const catalog = await mockGoalFilterAdapter.catalog(
    fixtureContext,
    new AbortController().signal,
  )
  const goal = emptyGoal(context, catalog.catalogVersion)
  addStat(goal.groups[0]!, catalog.stats[0]!)
  const identity = () =>
    jsonResponse({
      enabled: true,
      csrf: '',
      user: owner ? { id: owner, displayName: owner } : null,
    })
  vi.stubGlobal(
    'fetch',
    async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input)
      if (url.endsWith('/account/me')) {
        if (hold)
          await new Promise<void>((resolve) => {
            finish = resolve
          })
        return identity()
      }
      if (url.includes('/registry'))
        return jsonResponse({ workbenchBases: { solar: {} }, entries: [] })
      if (url.includes('/initial?'))
        return jsonResponse({
          ...initialFixture,
          state: { ...initialFixture.state, baseItemId: context.baseItemId },
        })
      if (url.includes('/catalog?'))
        return jsonResponse({
          ...catalog,
          context,
          minimumTiers: { [catalog.stats[0]!.statId]: [1, 2, 3] },
        })
      return fixtureFetch(input, init)
    },
  )
  await loadAccount()
  saveSupport('support-test-flat-goal', goal)
  const view = render(
    <QueryClientProvider
      client={
        new QueryClient({ defaultOptions: { queries: { retry: false } } })
      }
    >
      <AccountBootstrap>
        <CraftStart active />
      </AccountBootstrap>
    </QueryClientProvider>,
  )
  try {
    const min = await screen.findByRole('combobox', { name: 'Minimum tier' })
    const open = screen.getByRole('button', { name: 'Import item text' })
    fireEvent.change(min, { target: { value: '3' } })
    fireEvent.click(open)
    fireEvent.change(screen.getByLabelText('Starting item text'), {
      target: { value: 'Unsaved A text' },
    })
    hold = true
    fireEvent(
      window,
      new StorageEvent('storage', { key: 'hephaistos.account.changed' }),
    )
    expect(accountScope()).toBe('editor-A')
    expect(screen.queryByLabelText('Starting item text')).toBeNull()
    expect(loadStart('support-test-start')?.text).toBe('Unsaved A text')
    expect(
      readSupport('support-test-tier-goal', validGoal)?.groups[0]?.entries[0]
        ?.minimumTier,
    ).toBe(3)
    view.unmount()
    hold = false
    finish()
    for (owner of [null, 'editor-B', 'editor-A']) {
      await loadAccount()
      expect(loadStart('support-test-start')?.text).toBe(
        owner === 'editor-A' ? 'Unsaved A text' : undefined,
      )
      expect(
        readSupport('support-test-tier-goal', validGoal)?.groups[0]?.entries[0]
          ?.minimumTier,
      ).toBe(owner === 'editor-A' ? 3 : undefined)
    }
  } finally {
    view.unmount()
    hold = false
    owner = null
    finish?.()
    await loadAccount()
  }
})
