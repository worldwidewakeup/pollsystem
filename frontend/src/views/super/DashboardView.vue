<script setup lang="ts">
import { onMounted, ref } from 'vue'
import ScrollEnds from '@/components/ScrollEnds.vue'
import axios from 'axios'
import { useI18n } from 'vue-i18n'
import DemoAccountCard from '@/components/DemoAccountCard.vue'
import SubstackMembersCard from '@/components/SubstackMembersCard.vue'
import { setElectionCycle, type ElectionCycle } from '@/composables/useElectionCycle'

const { t } = useI18n()

interface AdminWorkloadRow {
  adminId: number
  email: string
  pending: number
  stale: number
  percentOfTotal: number
  warn: boolean
}
interface AdminWorkloadDto {
  totalPending: number
  warnThreshold: number
  rows: AdminWorkloadRow[]
}

type TextMode = 'BLOCK' | 'WARN'
interface FlagsDto {
  pollsDisabled: boolean
  updatedAt: string
  updatedBy: number | null
  /** Moderation: the mode in force, and the configured default (fly.toml). */
  textMode: TextMode
  textModeDefault: TextMode
}

const load = ref<AdminWorkloadDto | null>(null)
const loading = ref(false)
const error = ref<string | null>(null)

const flag = ref<FlagsDto | null>(null)
const flagBusy = ref(false)
const flagError = ref<string | null>(null)

async function fetchFlag() {
  try {
    flag.value = (await axios.get<FlagsDto>('/api/super/flags')).data
  } catch (e: any) {
    flagError.value = e?.response?.data?.message ?? t('super.dashboard.killSwitch.error')
  }
}

async function setPollsDisabled(disabled: boolean) {
  const msg = disabled
    ? t('super.dashboard.killSwitch.confirmDisable')
    : t('super.dashboard.killSwitch.confirmEnable')
  if (!window.confirm(msg)) return
  flagBusy.value = true
  flagError.value = null
  try {
    flag.value = (await axios.put<FlagsDto>('/api/super/flags/polls-disabled', { disabled })).data
  } catch (e: any) {
    flagError.value = e?.response?.data?.message ?? t('super.dashboard.killSwitch.error')
  } finally {
    flagBusy.value = false
  }
}

// Moderation (V45): what No does for a listed word outside comments. In force at once.
const modeBusy = ref(false)
const modeSaved = ref(false)
const modeError = ref<string | null>(null)
async function setTextMode(mode: TextMode) {
  modeBusy.value = true
  modeSaved.value = false
  modeError.value = null
  try {
    flag.value = (await axios.put<FlagsDto>('/api/super/flags/text-mode', { mode })).data
    modeSaved.value = true
  } catch (e: any) {
    modeError.value = e?.response?.data?.message ?? t('super.dashboard.moderation.error')
  } finally {
    modeBusy.value = false
  }
}

async function fetchLoad() {
  loading.value = true
  error.value = null
  try {
    const res = await axios.get<AdminWorkloadDto>('/api/super/admin-load')
    load.value = res.data
  } catch (e: any) {
    error.value = e?.response?.data?.message ?? t('super.dashboard.errorLoad')
  } finally {
    loading.value = false
  }
}

function pct(share: number): string {
  return `${(share * 100).toFixed(1)}%`
}

// Election cycle (V47): the year, day and kind the site's ballots belong to.
// Ballot titles start with its prefix ("2026 Midterm"); the state maps follow it.
const cycle = ref<ElectionCycle | null>(null)
const cycleYear = ref<number | null>(null)
const cycleDate = ref('')
const cycleKind = ref<'MIDTERM' | 'GENERAL'>('MIDTERM')
const cycleBusy = ref(false)
const cycleSaved = ref(false)
const cycleError = ref<string | null>(null)
function showCycle(c: ElectionCycle) {
  cycle.value = c
  cycleYear.value = c.year
  cycleDate.value = c.date
  cycleKind.value = c.kind
}
async function fetchCycle() {
  try { showCycle((await axios.get<ElectionCycle>('/api/election-cycle')).data) } catch { /* the card says it's unavailable */ }
}
async function saveCycle() {
  cycleBusy.value = true
  cycleSaved.value = false
  cycleError.value = null
  try {
    const next = (await axios.put<ElectionCycle>('/api/super/flags/election-cycle',
      { year: cycleYear.value, date: cycleDate.value, kind: cycleKind.value })).data
    showCycle(next)
    setElectionCycle(next)
    cycleSaved.value = true
  } catch (e: any) {
    cycleError.value = e?.response?.data?.message ?? t('super.dashboard.cycle.error')
  } finally {
    cycleBusy.value = false
  }
}

onMounted(() => {
  fetchLoad()
  fetchFlag()
  fetchCycle()
})
</script>

<template>
  <div class="mx-auto max-w-4xl py-8">
    <h1 class="mb-2 text-2xl font-semibold text-slate-800">{{ $t('super.dashboard.heading') }}</h1>
    <p class="mb-6 text-slate-600">{{ $t('super.dashboard.subtitle') }}</p>

    <div class="mb-8 grid gap-4 sm:grid-cols-[repeat(auto-fit,minmax(220px,1fr))]">
      <router-link
        to="/super/admin-requests"
        class="block rounded-lg border border-slate-200 bg-white p-5 no-underline transition-colors hover:border-slate-800"
      >
        <h3 class="mb-1 font-semibold text-slate-800">{{ $t('super.dashboard.linksAdminRequestsTitle') }}</h3>
        <p class="m-0 text-sm text-slate-600">
          {{ $t('super.dashboard.linksAdminRequestsDesc') }}
        </p>
      </router-link>
      <router-link
        to="/super/manage-users"
        class="block rounded-lg border border-slate-200 bg-white p-5 no-underline transition-colors hover:border-slate-800"
      >
        <h3 class="mb-1 font-semibold text-slate-800">{{ $t('super.dashboard.linksManageUsersTitle') }}</h3>
        <p class="m-0 text-sm text-slate-600">
          {{ $t('super.dashboard.linksManageUsersDesc') }}
        </p>
      </router-link>
      <router-link
        to="/super/poll-templates"
        class="block rounded-lg border border-slate-200 bg-white p-5 no-underline transition-colors hover:border-slate-800"
      >
        <h3 class="mb-1 font-semibold text-slate-800">{{ $t('super.dashboard.linksPollTemplatesTitle') }}</h3>
        <p class="m-0 text-sm text-slate-600">
          {{ $t('super.dashboard.linksPollTemplatesDesc') }}
        </p>
      </router-link>
      <router-link
        to="/super/ip-management"
        class="block rounded-lg border border-slate-200 bg-white p-5 no-underline transition-colors hover:border-slate-800"
      >
        <h3 class="mb-1 font-semibold text-slate-800">{{ $t('super.dashboard.linksIpManagementTitle') }}</h3>
        <p class="m-0 text-sm text-slate-600">{{ $t('super.dashboard.linksIpManagementDesc') }}</p>
      </router-link>
      <router-link
        to="/super/possible-bots"
        class="block rounded-lg border border-slate-200 bg-white p-5 no-underline transition-colors hover:border-slate-800"
        data-test="link-possible-bots"
      >
        <h3 class="mb-1 font-semibold text-slate-800">{{ $t('super.dashboard.linksPossibleBotsTitle') }}</h3>
        <p class="m-0 text-sm text-slate-600">{{ $t('super.dashboard.linksPossibleBotsDesc') }}</p>
      </router-link>
      <router-link
        to="/admin/manage-polls"
        class="block rounded-lg border border-slate-200 bg-white p-5 no-underline transition-colors hover:border-slate-800"
      >
        <h3 class="mb-1 font-semibold text-slate-800">{{ $t('super.dashboard.linksManagePollsTitle') }}</h3>
        <p class="m-0 text-sm text-slate-600">{{ $t('super.dashboard.linksManagePollsDesc') }}</p>
      </router-link>
    </div>

    <section
      class="mb-8 rounded-lg border p-5"
      :class="flag?.pollsDisabled ? 'border-red-300 bg-red-50' : 'border-slate-200 bg-white'"
    >
      <div class="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h2 class="font-semibold text-slate-800">{{ $t('super.dashboard.killSwitch.heading') }}</h2>
          <p class="m-0 mt-1 text-sm text-slate-600">
            <template v-if="flag">
              <span :class="flag.pollsDisabled ? 'font-semibold text-red-700' : 'font-semibold text-green-700'">
                {{ flag.pollsDisabled ? $t('super.dashboard.killSwitch.statusDisabled') : $t('super.dashboard.killSwitch.statusEnabled') }}
              </span>
              — {{ $t('super.dashboard.killSwitch.blurb') }}
            </template>
            <template v-else>{{ $t('common.loading') }}</template>
          </p>
          <p v-if="flagError" class="mt-1 text-xs text-red-700">{{ flagError }}</p>
        </div>
        <button
          v-if="flag"
          @click="setPollsDisabled(!flag.pollsDisabled)"
          :disabled="flagBusy"
          class="shrink-0 rounded px-4 py-2 text-sm font-semibold text-white disabled:opacity-60"
          :class="flag.pollsDisabled ? 'bg-green-700 hover:bg-green-800' : 'bg-red-700 hover:bg-red-800'"
        >
          {{ flagBusy
            ? $t('common.saving')
            : (flag.pollsDisabled ? $t('super.dashboard.killSwitch.enableButton') : $t('super.dashboard.killSwitch.disableButton')) }}
        </button>
      </div>
    </section>

    <section class="mb-8 rounded-lg border border-slate-200 bg-white p-5" data-test="moderation-card">
      <h2 class="font-semibold text-slate-800">{{ $t('super.dashboard.moderation.heading') }}</h2>
      <p class="m-0 mt-1 text-sm text-slate-600">{{ $t('super.dashboard.moderation.blurb') }}</p>
      <fieldset v-if="flag" class="mt-3 flex flex-col gap-2 border-0 p-0" :disabled="modeBusy">
        <legend class="sr-only">{{ $t('super.dashboard.moderation.heading') }}</legend>
        <label v-for="m in (['BLOCK', 'WARN'] as const)" :key="m" class="flex cursor-pointer items-start gap-2 text-sm">
          <input
            type="radio"
            name="text-mode"
            :value="m"
            :checked="flag.textMode === m"
            :data-test="`text-mode-${m.toLowerCase()}`"
            class="mt-1"
            @change="setTextMode(m)"
          />
          <span>
            <strong class="font-semibold text-slate-800">{{ $t(`super.dashboard.moderation.${m.toLowerCase()}`) }}</strong>
            <span v-if="flag.textModeDefault === m" class="ml-1 text-xs text-slate-500">{{ $t('super.dashboard.moderation.default') }}</span>
            <span class="block text-slate-600">{{ $t(`super.dashboard.moderation.${m.toLowerCase()}Desc`) }}</span>
          </span>
        </label>
      </fieldset>
      <p class="m-0 mt-2 text-xs text-slate-500">{{ $t('super.dashboard.moderation.comments') }}</p>
      <p v-if="modeSaved" class="m-0 mt-1 text-xs text-green-700" data-test="text-mode-saved">{{ $t('super.dashboard.moderation.saved') }}</p>
      <p v-if="modeError" class="m-0 mt-1 text-xs text-red-700">{{ modeError }}</p>
    </section>

    <section class="mb-8 rounded-lg border border-slate-200 bg-white p-5" data-test="cycle-card">
      <h2 class="font-semibold text-slate-800">{{ $t('super.dashboard.cycle.heading') }}</h2>
      <p class="m-0 mt-1 text-sm text-slate-600">{{ $t('super.dashboard.cycle.blurb') }}</p>
      <form v-if="cycle" class="mt-3 flex flex-wrap items-end gap-3 text-sm" @submit.prevent="saveCycle">
        <label class="flex flex-col gap-1 font-semibold text-slate-700">
          {{ $t('super.dashboard.cycle.year') }}
          <input v-model.number="cycleYear" type="number" min="2000" max="2100" step="2" data-test="cycle-year"
            class="w-28 rounded border border-slate-300 p-2 font-normal text-slate-900" />
        </label>
        <label class="flex flex-col gap-1 font-semibold text-slate-700">
          {{ $t('super.dashboard.cycle.date') }}
          <input v-model="cycleDate" type="date" data-test="cycle-date"
            class="rounded border border-slate-300 p-2 font-normal text-slate-900" />
        </label>
        <label class="flex flex-col gap-1 font-semibold text-slate-700">
          {{ $t('super.dashboard.cycle.kind') }}
          <select v-model="cycleKind" data-test="cycle-kind" class="rounded border border-slate-300 p-2 font-normal text-slate-900">
            <option value="MIDTERM">{{ $t('super.dashboard.cycle.midterm') }}</option>
            <option value="GENERAL">{{ $t('super.dashboard.cycle.general') }}</option>
          </select>
        </label>
        <button type="submit" :disabled="cycleBusy" data-test="cycle-save"
          class="rounded bg-slate-800 px-4 py-2 text-white hover:bg-slate-900 disabled:opacity-60">
          {{ cycleBusy ? $t('common.saving') : $t('common.save') }}
        </button>
      </form>
      <p v-if="cycle" class="m-0 mt-2 text-xs text-slate-500" data-test="cycle-prefix">{{ $t('super.dashboard.cycle.prefix', { prefix: cycle.titlePrefix }) }}</p>
      <p v-else class="m-0 mt-2 text-xs text-slate-500">{{ $t('super.dashboard.cycle.unavailable') }}</p>
      <p v-if="cycleSaved" class="m-0 mt-1 text-xs text-green-700" data-test="cycle-saved">{{ $t('super.dashboard.cycle.saved') }}</p>
      <p v-if="cycleError" class="m-0 mt-1 text-xs text-red-700">{{ cycleError }}</p>
    </section>

    <DemoAccountCard />

    <SubstackMembersCard />

    <section>
      <div class="mb-2 flex items-center justify-between">
        <h2 class="text-lg font-semibold text-slate-700">{{ $t('super.dashboard.workloadHeading') }}</h2>
        <button
          @click="fetchLoad"
          :disabled="loading"
          class="rounded border border-slate-300 bg-white px-3 py-1 text-xs hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-50"
        >
          {{ loading ? $t('common.loading') : $t('super.dashboard.refresh') }}
        </button>
      </div>

      <p v-if="error" class="text-sm text-red-700">{{ error }}</p>

      <template v-if="load">
        <p class="mb-2 text-sm text-slate-600">
          {{ $t('super.dashboard.totalOutstanding') }}
          <strong class="font-semibold text-slate-800">{{ load.totalPending }}</strong>
        </p>

        <p v-if="load.rows.length === 0" class="text-sm text-slate-500">
          {{ $t('super.dashboard.noAssigned') }}
        </p>
        <ScrollEnds v-else>
        <table class="w-full border-collapse text-sm">
          <thead>
            <tr class="bg-slate-50 text-left">
              <th class="border-b border-slate-200 p-2 font-semibold text-slate-700">{{ $t('super.dashboard.colAdmin') }}</th>
              <th class="border-b border-slate-200 p-2 font-semibold text-slate-700">{{ $t('super.dashboard.colPending') }}</th>
              <th class="border-b border-slate-200 p-2 font-semibold text-slate-700">
                {{ $t('super.dashboard.colPctTotal') }}
              </th>
              <th class="border-b border-slate-200 p-2 font-semibold text-slate-700">
                {{ $t('super.dashboard.colStale') }}
              </th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in load.rows" :key="row.adminId">
              <td class="border-b border-slate-100 p-2">{{ row.email }}</td>
              <td class="border-b border-slate-100 p-2 font-mono">{{ row.pending }}</td>
              <td class="border-b border-slate-100 p-2">
                <span :class="row.warn ? 'font-semibold text-orange-700' : 'text-slate-700'">
                  {{ pct(row.percentOfTotal) }}
                </span>
                <span
                  v-if="row.warn"
                  class="ml-1 rounded bg-orange-500 px-1.5 py-0.5 text-xs text-white"
                  :title="t('super.dashboard.warnTitle', { threshold: pct(load.warnThreshold) })"
                >⚠</span>
              </td>
              <td class="border-b border-slate-100 p-2 font-mono">{{ row.stale }}</td>
            </tr>
          </tbody>
        </table>
        </ScrollEnds>
        <p class="mt-2 text-xs text-slate-500">
          {{ $t('super.dashboard.footnote', { threshold: pct(load.warnThreshold), key: 'app.super.workload-warn-threshold' }) }}
        </p>
      </template>
    </section>
  </div>
</template>
