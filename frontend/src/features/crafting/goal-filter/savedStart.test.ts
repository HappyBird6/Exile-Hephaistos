import { expect, it } from 'vitest'
import { saveSupport } from '../method-search/supportStorage'
import {
  loadStart,
  restoredStart,
  savedSupportRequest,
  supportEditorStartKey,
  supportStartKey,
} from './savedStart'
import { baseIdForKey } from '../baseRegistry'
import { requestFixture } from '../path-tree/fixtures.test-support'

it('preserves a numeric request while saving and restoring a tier request with a rune and quality zero', () => {
  const legacy = requestFixture()
  const startingItem = legacy.start.item
  startingItem.augmentSockets = 1
  startingItem.installedAugments = [{ slotIndex: 0, augmentId: 'Iron_Rune' }]
  startingItem.equipmentQuality = 0
  legacy.goal.groups[0]!.entries[0]!.range = { min: 20, max: null }
  const saved = {
    base: 'solar',
    text: '',
    item: startingItem,
    rulesetIdentity: legacy.start.provenance.rulesetIdentity,
    abstractQuality40: false,
    editing: false,
    started: true,
    levelEdited: false,
    searchRequest: legacy,
  }
  saveSupport(supportStartKey, saved)
  const key = supportEditorStartKey()
  expect(key).not.toBe(supportStartKey)
  expect(restoredStart(key).searchRequest).toEqual(legacy)
  const tier = structuredClone(legacy)
  tier.clientRequestId = crypto.randomUUID()
  const row = tier.goal.groups[0]!.entries[0]!
  row.range = { min: null, max: null }
  row.minimumTier = 3
  saveSupport(key, { ...saved, searchRequest: tier })
  expect(supportEditorStartKey()).toBe(key)
  expect(restoredStart(key)).toMatchObject({
    item: startingItem,
    searchRequest: tier,
  })
  expect(loadStart(supportStartKey)).toEqual(saved)
  expect(savedSupportRequest(legacy.clientRequestId)).toEqual(legacy)
  expect(savedSupportRequest(tier.clientRequestId)).toEqual(tier)
})

it('restores editor items with omitted optional defaults and keeps the immutable request', () => {
  const request = requestFixture()
  const {
    augmentSockets: _sockets,
    catalystQuality: _quality,
    ...item
  } = request.start.item
  void _sockets
  void _quality
  const data = {
    base: 'solar',
    text: 'Solar Amulet',
    item,
    rulesetIdentity: request.start.provenance.rulesetIdentity,
    abstractQuality40: false,
    editing: false,
    started: true,
    levelEdited: false,
    searchRequest: request,
  }
  saveSupport('start', data)
  expect(restoredStart('support-test-start')).toMatchObject({
    item,
    editing: true,
    started: false,
    searchRequest: null,
  })
  saveSupport('support-test-start', {
    ...data,
    text: 'new draft',
    searchRequest: null,
  })
  expect(restoredStart('support-test-start')).toMatchObject({
    text: 'new draft',
  })
  expect(loadStart()).toEqual(data)
  expect(restoredStart()).toEqual({ ...data, abstractQuality: 0 })
  request.goal.groups[0]!.entries[0]!.statId =
    'hephaistos:v1:pseudo:total_cold_resistance'
  saveSupport('start', data)
  expect(restoredStart()).toMatchObject({
    editing: true,
    searchRequest: request,
    item,
  })
  expect(loadStart()).toEqual(data)
  request.goal.groups[0]!.entries[0]!.statId =
    'hephaistos:v1:implicit:base_spirit_from_equipment'
  saveSupport('start', data)
  expect(restoredStart()).toMatchObject({
    editing: true,
    searchRequest: null,
    item,
  })
  expect(loadStart()?.searchRequest?.goal).toEqual(request.goal)
})

it('retains the exact fractured modifier through saved start and restoration', () => {
  const request = requestFixture()
  const item = {
    ...request.start.item,
    rarity: 'RARE' as const,
    explicits: [{ modifierId: 'p', values: { life: 17 }, fractured: true }],
  }
  saveSupport('start', {
    base: 'solar',
    text: '+17 to maximum Life (fractured)',
    item,
    rulesetIdentity: request.start.provenance.rulesetIdentity,
    abstractQuality40: false,
    editing: true,
    started: false,
    levelEdited: false,
    searchRequest: null,
  })
  expect(loadStart()?.item).toEqual(item)
  expect(restoredStart()).toMatchObject({ item })
})

it('restores the chosen quality currency for test sessions only and never reuses a quality request for another base or group operation', () => {
  const request = requestFixture()
  request.start.item.baseItemId = baseIdForKey('solar')!
  request.goal.general.baseItemId = request.start.item.baseItemId
  request.goal.general.quality = 40
  request.goal.groups[0]!.disabled = true
  request.goal.groups[0]!.entries = []
  request.qualityCatalyst = 'Flesh_Catalyst'
  const saved = {
    base: 'solar',
    text: 'Solar Amulet',
    item: request.start.item,
    rulesetIdentity: request.start.provenance.rulesetIdentity,
    abstractQuality40: false,
    editing: false,
    started: true,
    levelEdited: false,
    searchRequest: request,
  }
  saveSupport('support-test-start', saved)
  expect(restoredStart('support-test-start')).toMatchObject({
    testQualityChoice: 'Flesh_Catalyst',
    searchRequest: request,
  })
  saveSupport('support-test-start', {
    ...saved,
    item: { ...saved.item, baseItemId: 'other-base' },
  })
  expect(restoredStart('support-test-start')).toMatchObject({
    testQualityChoice: null,
    searchRequest: null,
    editing: true,
  })
  saveSupport('support-test-start', { ...saved, base: 'ring' })
  expect(restoredStart('support-test-start')).toMatchObject({
    testQualityChoice: null,
    searchRequest: null,
    editing: true,
  })
  request.goal.groups[0]!.disabled = false
  request.goal.groups[0]!.type = 'COUNT'
  request.goal.groups[0]!.range = { min: 1, max: null }
  saveSupport('support-test-start', saved)
  expect(restoredStart('support-test-start')).toMatchObject({
    testQualityChoice: null,
    searchRequest: null,
    editing: true,
  })
  expect(
    loadStart('support-test-start')?.searchRequest?.goal.groups[0]?.type,
  ).toBe('COUNT')
  request.qualityCatalyst = 'Refined_Flesh_Catalyst'
  saveSupport('support-test-start', saved)
  expect(loadStart('support-test-start')).toBeNull()
})
