import { afterEach, describe, expect, it, vi } from 'vitest'
import fixture from '../../../docs/contracts/identifier-transport-v1/fixture.json'
import {
  craftingFetch,
  gameIdHeader,
  gameIdIdentity,
  transformGameIds,
} from './gameIdTransport'

afterEach(() => vi.unstubAllGlobals())
describe('identifier transport', () => {
  it('shares exact mappings with Java and preserves free text and nested keys', () => {
    expect(transformGameIds(fixture.plain, true)).toEqual(fixture.compact)
    expect(transformGameIds(fixture.compact, false)).toEqual(fixture.plain)
    const conflicting = structuredClone(fixture.plain)
    Object.assign(
      conflicting.state.explicits[0]!.values,
      fixture.compact.state.explicits[0]!.values,
    )
    expect(() => transformGameIds(conflicting, true)).toThrow('Conflicting')
  })
  it('negotiates before compressing requests and decodes responses for existing consumers', async () => {
    const fetch = vi.fn().mockImplementation(() =>
      Promise.resolve(
        new Response(JSON.stringify(fixture.compact), {
          headers: {
            [gameIdHeader]: gameIdIdentity,
            'X-Crafting-Ruleset': 'transport-test',
          },
        }),
      ),
    )
    vi.stubGlobal('fetch', fetch)
    const response = await craftingFetch('/api/v1/crafting/workbench/initial')
    expect(await response.json()).toEqual(fixture.plain)
    await craftingFetch('/api/v1/crafting/workbench/apply', {
      method: 'POST',
      headers: { 'X-Crafting-Ruleset': 'transport-test' },
      body: JSON.stringify(fixture.plain),
    })
    const init = fetch.mock.calls[1]![1]
    expect(JSON.parse(init.body)).toEqual(fixture.compact)
    expect(init.headers.get('X-Crafting-Ids-Body')).toBe('compact')
  })
  it('preserves the ruleset problem when a compact request is rejected before negotiation', async () => {
    const problem = {
      type: 'about:blank',
      title: 'Ruleset identity rejected',
      status: 422,
      detail:
        'This craft belongs to another ruleset. Its saved record is preserved and cannot be executed by the current engine.',
      code: 'RULESET_IDENTITY_MISMATCH',
    }
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(
        new Response('{}', {
          headers: {
            [gameIdHeader]: gameIdIdentity,
            'X-Crafting-Ruleset': 'old',
          },
        }),
      )
      .mockResolvedValueOnce(
        new Response(JSON.stringify(problem), {
          status: 422,
          headers: {
            'X-Crafting-Ruleset': 'new',
            'Content-Type': 'application/problem+json',
          },
        }),
      )
    vi.stubGlobal('fetch', fetch)
    await craftingFetch('/api/v1/crafting/workbench/initial')
    const response = await craftingFetch(
      '/api/v1/crafting/support/goal-filters/test-routes',
      { method: 'POST', headers: { 'X-Crafting-Ruleset': 'old' }, body: '{}' },
    )
    expect(fetch.mock.calls[1]![1].headers.get('X-Crafting-Ids-Body')).toBe(
      'compact',
    )
    expect(response.status).toBe(422)
    expect(response.headers.get('X-Crafting-Ruleset')).toBe('new')
    expect(await response.json()).toEqual(problem)
    fetch.mockResolvedValueOnce(new Response('{}'))
    await craftingFetch('/api/v1/crafting/support/goal-filters/test-routes', {
      method: 'POST',
      headers: { 'X-Crafting-Ruleset': 'old' },
      body: JSON.stringify(fixture.plain),
    })
    const next = fetch.mock.calls[2]![1]
    expect(next.headers.has('X-Crafting-Ids-Body')).toBe(false)
    expect(JSON.parse(next.body)).toEqual(fixture.plain)
  })
  it.each([429, 502, 422])(
    'skips inspecting unrelated or uncompressed responses (%i)',
    async (status) => {
      const compact = status !== 422
      const failed = new Response(
        status === 502 ? '<html>Bad Gateway</html>' : '{}',
        { status },
      )
      const clone = vi.spyOn(failed, 'clone')
      const fetch = vi
        .fn()
        .mockResolvedValueOnce(
          new Response('{}', {
            headers: compact
              ? { [gameIdHeader]: gameIdIdentity, 'X-Crafting-Ruleset': 'old' }
              : {},
          }),
        )
        .mockResolvedValueOnce(failed)
      vi.stubGlobal('fetch', fetch)
      await craftingFetch('/api/v1/crafting/workbench/initial')
      const result = craftingFetch(
        '/api/v1/crafting/support/goal-filters/test-routes',
        {
          method: 'POST',
          headers: { 'X-Crafting-Ruleset': 'old' },
          body: '{}',
        },
      )
      if (compact)
        await expect(result).rejects.toThrow('Identifier transport changed')
      else expect(await result).toBe(failed)
      expect(clone).not.toHaveBeenCalled()
    },
  )
  it('uses plain bodies with a server that does not acknowledge this wire revision', async () => {
    const fetch = vi.fn().mockImplementation(() =>
      Promise.resolve(
        new Response(JSON.stringify(fixture.plain), {
          headers: { 'X-Crafting-Ruleset': 'old-server' },
        }),
      ),
    )
    vi.stubGlobal('fetch', fetch)
    const response = await craftingFetch('/api/v1/crafting/workbench/initial')
    expect(await response.json()).toEqual(fixture.plain)
    const body = JSON.stringify(fixture.plain)
    await craftingFetch('/api/v1/crafting/workbench/apply', {
      method: 'POST',
      headers: { 'X-Crafting-Ruleset': 'old-server' },
      body,
    })
    expect(fetch.mock.calls[1]![1].body).toBe(body)
    expect(fetch.mock.calls[1]![1].headers.has('X-Crafting-Ids-Body')).toBe(
      false,
    )
  })
  it('restores the negotiated snapshot for json, text and cloned responses', async () => {
    const body = { state: { snapshotId: 's' } }
    const fetch = vi.fn(() =>
      Promise.resolve(
        new Response(JSON.stringify(body), {
          headers: { [gameIdHeader]: gameIdIdentity + '.s' },
        }),
      ),
    )
    vi.stubGlobal('fetch', fetch)
    const result = await craftingFetch('/api/v1/crafting/workbench/apply')
    const expected = { ...body, snapshotId: 's' }
    expect(JSON.parse(await result.clone().text())).toEqual(expected)
    expect(await result.json()).toEqual(expected)
  })
  it('keeps signed repeat bodies byte-for-byte unchanged', async () => {
    const fetch = vi.fn().mockResolvedValue(new Response('{}'))
    vi.stubGlobal('fetch', fetch)
    const init = { method: 'POST', body: JSON.stringify(fixture.plain) }
    await craftingFetch('/api/v1/crafting/workbench/chaos-repeat', init)
    expect(fetch).toHaveBeenCalledWith(
      '/api/v1/crafting/workbench/chaos-repeat',
      init,
    )
  })
})
