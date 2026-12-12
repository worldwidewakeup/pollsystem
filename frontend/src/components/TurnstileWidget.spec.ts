import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import axios from 'axios'
import TurnstileWidget, { resetTurnstileCache } from './TurnstileWidget.vue'

vi.mock('axios')

// The bot check (2026-12-11): hidden while the backend has no keys; with a
// key it renders Cloudflare's widget and passes on the token it gets.
describe('TurnstileWidget', () => {
  // Catch the <script> instead of letting the test browser download it.
  let added: HTMLScriptElement[] = []
  beforeEach(() => {
    added = []
    vi.spyOn(document.head, 'appendChild').mockImplementation((el: any) => { added.push(el); return el })
  })
  afterEach(() => {
    vi.restoreAllMocks()
    resetTurnstileCache()
    delete (window as any).turnstile
  })

  it('does nothing while the check is off', async () => {
    vi.mocked(axios.get).mockResolvedValue({ data: { siteKey: '' } })
    const w = mount(TurnstileWidget)
    await flushPromises()
    expect(w.emitted('needed')).toBeUndefined()
    expect(added).toHaveLength(0)
  })

  it('with a key, loads the widget and hands over its token; reset() clears it', async () => {
    vi.mocked(axios.get).mockResolvedValue({ data: { siteKey: 'site-key' } })
    let opts: any
    const fake = { render: vi.fn((_el, o) => { opts = o; return 'w1' }), reset: vi.fn(), remove: vi.fn() }
    const w = mount(TurnstileWidget)
    await flushPromises()
    expect(w.emitted('needed')).toEqual([[true]])
    const script = added[0]
    expect(script.src).toContain('challenges.cloudflare.com/turnstile')
    ;(window as any).turnstile = fake
    script.onload!(new Event('load'))
    await flushPromises()
    expect(opts.sitekey).toBe('site-key')

    opts.callback('tok-1')
    expect(w.emitted('update:modelValue')!.at(-1)).toEqual(['tok-1'])
    ;(w.vm as any).reset()
    expect(fake.reset).toHaveBeenCalledWith('w1')
    expect(w.emitted('update:modelValue')!.at(-1)).toEqual([''])
    w.unmount()
    expect(fake.remove).toHaveBeenCalledWith('w1')
  })

  it("if Cloudflare's script won't load, the form isn't blocked", async () => {
    vi.mocked(axios.get).mockResolvedValue({ data: { siteKey: 'site-key' } })
    const w = mount(TurnstileWidget)
    await flushPromises()
    const script = added[0]
    script.onerror!(new Event('error'))
    await flushPromises()
    expect(w.emitted('needed')).toEqual([[true], [false]])
  })
})
