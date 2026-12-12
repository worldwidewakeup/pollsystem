import { describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import axios from 'axios'
import { createI18n } from 'vue-i18n'
import en from '@/i18n/en.json'
import PossibleBotsView from './PossibleBotsView.vue'

vi.mock('axios')

function mountWith(rows: unknown[]) {
  vi.mocked(axios.get).mockResolvedValue({ data: rows })
  const i18n = createI18n({ legacy: false, locale: 'en', messages: { en } })
  return mount(PossibleBotsView, { global: { plugins: [i18n] } })
}

function key(d: Date) {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

// Possible bots report (2026-12-11).
describe('PossibleBotsView', () => {
  it('charts the last 30 days and lists each flag with both zips, states and the phone', async () => {
    const now = new Date()
    const yesterday = new Date(now.getFullYear(), now.getMonth(), now.getDate() - 1, 12)
    const w = mountWith([
      { userId: 2, email: 'b@x.us', flaggedAt: now.toISOString(), billingZipcode: '97201', billingStates: 'OR',
        registrationZipcode: '90001', registrationStates: 'CA', phone: '+15550001111' },
      { userId: 1, email: 'a@x.us', flaggedAt: yesterday.toISOString(), billingZipcode: '98225', billingStates: 'WA',
        registrationZipcode: '80202', registrationStates: 'CO', phone: null },
      { userId: 3, email: 'c@x.us', flaggedAt: yesterday.toISOString(), billingZipcode: '98225', billingStates: 'WA',
        registrationZipcode: '80202', registrationStates: 'CO', phone: null },
    ])
    await flushPromises()
    expect(axios.get).toHaveBeenCalledWith('/api/super/possible-bots')
    expect(w.findAll('[data-test^="bot-day-"]')).toHaveLength(30)
    expect(w.find(`[data-test="bot-day-${key(now)}"]`).attributes('data-count')).toBe('1')
    expect(w.find(`[data-test="bot-day-${key(yesterday)}"]`).attributes('data-count')).toBe('2')
    expect(w.text()).toContain('3 in the last 30 days')

    const row = w.find('[data-test="possible-bot-2"]').text()
    expect(row).toContain('97201 (OR)')
    expect(row).toContain('90001 (CA)')
    expect(row).toContain('+15550001111')
    expect(row).toContain('b@x.us')
  })

  it('says so when nobody is flagged', async () => {
    const w = mountWith([])
    await flushPromises()
    expect(w.find('[data-test="possible-bots-none"]').exists()).toBe(true)
    expect(w.text()).toContain('0 in the last 30 days')
  })
})
