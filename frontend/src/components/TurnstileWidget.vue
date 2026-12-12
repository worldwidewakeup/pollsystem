<script lang="ts">
import axios from 'axios'
// Shared by every widget on the page: the site key is fetched once, and
// Cloudflare's script is loaded once.
let siteKeyPromise: Promise<string> | null = null
let scriptPromise: Promise<void> | null = null

function siteKey(): Promise<string> {
  siteKeyPromise ??= Promise.resolve()
    .then(() => axios.get<{ siteKey: string }>('/api/auth/turnstile'))
    .then((r) => r?.data?.siteKey ?? '')
    .catch(() => '')
  return siteKeyPromise
}

function loadScript(): Promise<void> {
  scriptPromise ??= new Promise((resolve, reject) => {
    const s = document.createElement('script')
    s.src = 'https://challenges.cloudflare.com/turnstile/v0/api.js?render=explicit'
    s.async = true
    s.onload = () => resolve()
    s.onerror = () => reject(new Error('Turnstile script failed to load'))
    document.head.appendChild(s)
  })
  return scriptPromise
}

/** Test hook: forget the cached key and script. */
export function resetTurnstileCache() {
  siteKeyPromise = null
  scriptPromise = null
}
</script>

<script setup lang="ts">
// Cloudflare Turnstile bot check (2026-12-11), on the sign-in and register
// forms. Usually invisible: Cloudflare decides in the background and hands
// over a token, which the form sends with its request. Shows nothing while
// the backend has no keys (the check is off). A token works once, so the
// form calls reset() after each request.
import { onBeforeUnmount, onMounted, ref } from 'vue'

interface TurnstileApi {
  render: (el: HTMLElement, opts: Record<string, unknown>) => string
  reset: (id: string) => void
  remove: (id: string) => void
}

const token = defineModel<string>({ default: '' })
const emit = defineEmits<{ (e: 'needed', needed: boolean): void }>()
const box = ref<HTMLElement | null>(null)
let widgetId: string | null = null

function api(): TurnstileApi | undefined {
  return (window as unknown as { turnstile?: TurnstileApi }).turnstile
}

onMounted(async () => {
  const key = await siteKey()
  if (!key) return
  emit('needed', true)
  try {
    await loadScript()
  } catch {
    // Couldn't load Cloudflare's script: let the form try anyway; the
    // backend lets requests through when Cloudflare is unreachable.
    emit('needed', false)
    return
  }
  if (!box.value || !api()) return
  widgetId = api()!.render(box.value, {
    sitekey: key,
    callback: (t: string) => { token.value = t },
    'expired-callback': () => { token.value = '' },
    'error-callback': () => { token.value = '' }
  })
})

onBeforeUnmount(() => {
  if (widgetId) api()?.remove(widgetId)
})

/** A token works once: get a fresh one after each request. */
function reset() {
  token.value = ''
  if (widgetId) api()?.reset(widgetId)
}

defineExpose({ reset })
</script>

<template>
  <div ref="box" class="flex justify-center" data-test="turnstile" />
</template>
