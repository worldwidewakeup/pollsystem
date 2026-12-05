import { describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createI18n } from 'vue-i18n'
import en from '@/i18n/en.json'
import { useAuthStore } from '@/stores/auth'
import SignInCodeForm from './SignInCodeForm.vue'

vi.mock('axios')

function mountForm() {
  setActivePinia(createPinia())
  const i18n = createI18n({ legacy: false, locale: 'en', messages: { en } })
  return mount(SignInCodeForm, { props: { email: 'a@b.c' }, global: { plugins: [i18n] } })
}

// Pasting the code (2026-12-05): the box used to cap the text at 7
// characters, so a paste with anything extra (the email's indentation, a
// line break) lost its last digit.
describe('SignInCodeForm: the code box', () => {
  it.each([
    ['123 456', '123 456'],
    ['    123 456', '123 456'],          // the email's indented line
    ['123 456\n', '123 456'],
    [' 123 456 ', '123 456'],  // non-breaking spaces
    ['123456', '123 456'],
    ['Code: 123-456 (expires in 15 minutes)', '123 456'],
    ['12', '12'],
    ['1234', '123 4'],
    ['1234567', '123 456'],              // a 7th digit is dropped
  ])('%j shows as %j', async (pasted, shown) => {
    const w = mountForm()
    const input = w.find('[data-test="sign-in-code-input"]')
    await input.setValue(pasted)
    expect((input.element as HTMLInputElement).value).toBe(shown)
  })

  it('sends the 6 digits it shows', async () => {
    const w = mountForm()
    const auth = useAuthStore()
    const redeem = vi.spyOn(auth, 'redeemCode').mockResolvedValue()
    await w.find('[data-test="sign-in-code-input"]').setValue('  987 654\n')
    await w.find('form').trigger('submit')
    await flushPromises()
    expect(redeem).toHaveBeenCalledWith('a@b.c', '987 654')
  })
})
