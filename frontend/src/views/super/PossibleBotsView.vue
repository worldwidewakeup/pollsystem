<script setup lang="ts">
// Possible bots (decided 2026-12-11): members whose card is billed in a
// different state from the zipcode they registered with. Flagged only: they
// register and vote as usual. Supers only.
import axios from 'axios'
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'

interface PossibleBot {
  userId: number
  email: string | null
  flaggedAt: string
  billingZipcode: string
  billingStates: string
  registrationZipcode: string
  registrationStates: string
  phone: string | null
}

const { t, locale } = useI18n()
const rows = ref<PossibleBot[]>([])
const loading = ref(true)
const error = ref<string | null>(null)

/** The chart covers the last 30 days, oldest first, including days with none. */
const DAYS = 30

function dayKey(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

const days = computed(() => {
  const counts = new Map<string, number>()
  for (const r of rows.value) {
    const k = dayKey(new Date(r.flaggedAt))
    counts.set(k, (counts.get(k) ?? 0) + 1)
  }
  const out: { key: string; label: string; count: number }[] = []
  const today = new Date()
  for (let i = DAYS - 1; i >= 0; i--) {
    const d = new Date(today.getFullYear(), today.getMonth(), today.getDate() - i)
    const key = dayKey(d)
    out.push({ key, label: d.toLocaleDateString(locale.value, { month: 'short', day: 'numeric' }), count: counts.get(key) ?? 0 })
  }
  return out
})

const max = computed(() => Math.max(1, ...days.value.map((d) => d.count)))
const inChart = computed(() => days.value.reduce((n, d) => n + d.count, 0))

function when(iso: string): string {
  return new Date(iso).toLocaleString(locale.value, { dateStyle: 'medium', timeStyle: 'short' })
}

onMounted(async () => {
  try {
    rows.value = (await axios.get<PossibleBot[]>('/api/super/possible-bots')).data
  } catch {
    error.value = t('super.possibleBots.loadError')
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <div class="mx-auto max-w-5xl py-6">
    <h1 class="mb-2 text-2xl font-semibold text-slate-800">{{ $t('super.possibleBots.title') }}</h1>
    <p class="mb-6 text-sm text-slate-600">{{ $t('super.possibleBots.intro') }}</p>

    <p v-if="loading" class="text-sm text-slate-500">{{ $t('common.loading') }}</p>
    <p v-else-if="error" class="text-sm text-red-700" role="alert">{{ error }}</p>
    <template v-else>
      <section class="mb-8 rounded-lg border border-slate-200 bg-white p-5" data-test="possible-bots-chart">
        <h2 class="mb-1 font-semibold text-slate-800">{{ $t('super.possibleBots.chartHeading') }}</h2>
        <p class="mb-4 text-sm text-slate-600">{{ $t('super.possibleBots.chartTotal', { n: inChart }) }}</p>
        <div class="flex h-40 items-end gap-1" role="img" :aria-label="$t('super.possibleBots.chartHeading')">
          <div
            v-for="d in days"
            :key="d.key"
            class="flex h-full flex-1 flex-col items-center justify-end"
            :title="`${d.label}: ${d.count}`"
            :data-test="`bot-day-${d.key}`"
            :data-count="d.count"
          >
            <span v-if="d.count" class="mb-1 text-xs text-slate-700">{{ d.count }}</span>
            <div class="w-full rounded-t bg-amber-500" :style="{ height: `${(d.count / max) * 100}%`, minHeight: d.count ? '4px' : '0' }" />
          </div>
        </div>
        <div class="mt-1 flex justify-between text-xs text-slate-500">
          <span>{{ days[0].label }}</span>
          <span>{{ days[days.length - 1].label }}</span>
        </div>
      </section>

      <p v-if="!rows.length" class="text-sm text-slate-600" data-test="possible-bots-none">{{ $t('super.possibleBots.none') }}</p>
      <div v-else class="overflow-x-auto rounded-lg border border-slate-200 bg-white">
        <table class="w-full text-left text-sm" data-test="possible-bots-table">
          <thead class="bg-slate-50 text-slate-600">
            <tr>
              <th class="p-2">{{ $t('super.possibleBots.colDate') }}</th>
              <th class="p-2">{{ $t('super.possibleBots.colBilling') }}</th>
              <th class="p-2">{{ $t('super.possibleBots.colRegistration') }}</th>
              <th class="p-2">{{ $t('super.possibleBots.colPhone') }}</th>
              <th class="p-2">{{ $t('super.possibleBots.colEmail') }}</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in rows" :key="r.userId" class="border-t border-slate-100" :data-test="`possible-bot-${r.userId}`">
              <td class="whitespace-nowrap p-2">{{ when(r.flaggedAt) }}</td>
              <td class="whitespace-nowrap p-2">{{ r.billingZipcode }} ({{ r.billingStates }})</td>
              <td class="whitespace-nowrap p-2">{{ r.registrationZipcode }} ({{ r.registrationStates }})</td>
              <td class="whitespace-nowrap p-2">{{ r.phone ?? '—' }}</td>
              <td class="p-2">{{ r.email ?? '—' }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>
  </div>
</template>
