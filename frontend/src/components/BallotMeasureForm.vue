<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import axios from 'axios'
import { reviewText } from '@/composables/useTextModeration'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import PurviewSetter from '@/components/PurviewSetter.vue'
import { ScopeLevel, type Purview } from '@/types'

const { t } = useI18n()

interface BallotMeasureInitial {
  id: number
  pollTypeId: number
  electionId: number | null
  title: string
  summary: string
  effectiveDate: string  // YYYY-MM-DD
  closeDate: string | null
  // A referendum's own area and the ballot measures copied from it (V52).
  scopeLevel?: ScopeLevel | null
  regionIds?: number[]
  regionStateIds?: number[]
  copies?: { id: number; electionId: number; electionTitle: string; status: string }[]
}

interface CreatorPollSummary {
  id: number
  type: 'Questionnaire' | 'Election' | 'BallotMeasure'
  title: string
  status: string
  closeDate: string | null
  createdAt: string
}

const props = defineProps<{
  pollTypeId: number
  initial?: BallotMeasureInitial
  /**
   * A referendum (2026-12-05): its own area (Nationwide, states or counties),
   * voted on by itself; the election is an optional "Parent Election" that it's
   * copied onto as a draft ballot measure.
   */
  referendum?: boolean
}>()

// A referendum's area, like an election's: County, State or Nationwide.
const REFERENDUM_LEVELS = [ScopeLevel.COUNTY, ScopeLevel.STATE, ScopeLevel.NATIONAL]
const initialPurview = props.initial?.scopeLevel
  ? { scopeLevel: props.initial.scopeLevel, regionIds: props.initial.regionIds ?? [], zipcodes: [] as string[], regionStateIds: props.initial.regionStateIds ?? [] }
  : null
const purview = ref<Purview>(props.initial?.scopeLevel
  ? { scopeLevel: props.initial.scopeLevel, regionIds: props.initial.regionIds ?? [], zipcodes: [] }
  : { scopeLevel: ScopeLevel.STATE, regionIds: [], zipcodes: [] })
const copies = ref(props.initial?.copies ?? [])

const router = useRouter()

function toLocalInput(iso: string | null): string {
  if (!iso) return ''
  const d = new Date(iso)
  const pad = (n: number) => String(n).padStart(2, '0')
  return (
    `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}` +
    `T${pad(d.getHours())}:${pad(d.getMinutes())}`
  )
}

const form = reactive({
  electionId: props.initial?.electionId ?? null as number | null,
  title: props.initial?.title ?? '',
  summary: props.initial?.summary ?? '',
  effectiveDate: props.initial?.effectiveDate ?? '',
  closeDate: toLocalInput(props.initial?.closeDate ?? null)
})

const elections = ref<CreatorPollSummary[]>([])
const loadingElections = ref(false)

const draftId = ref<number | null>(props.initial?.id ?? null)
const submitting = ref(false)
const error = ref<string | null>(null)
const message = ref<string | null>(null)
const closeWarning = ref<string | null>(null)

async function loadElections() {
  loadingElections.value = true
  try {
    const res = await axios.get<CreatorPollSummary[]>('/api/creator/polls')
    elections.value = res.data.filter(p => p.type === 'Election')
  } catch {
    error.value = t('form.ballotMeasure.electionsLoadFailed')
  } finally {
    loadingElections.value = false
  }
}

// Under a draft election, a measure isn't published on its own: it goes live
// when the election is published (decided 2026-10-15).
// A referendum publishes by itself: its election only receives a copy.
const draftElection = computed(() => props.referendum ? null : elections.value.find(e => e.id === form.electionId && e.status === 'DRAFT') ?? null)

function payload() {
  return {
    pollTypeId: props.pollTypeId,
    electionId: form.electionId,
    title: form.title.trim(),
    summary: form.summary.trim(),
    effectiveDate: form.effectiveDate,
    closeDate: form.closeDate ? new Date(form.closeDate).toISOString() : null,
    ...(props.referendum ? {
      scopeLevel: purview.value.scopeLevel,
      regionIds: purview.value.scopeLevel === ScopeLevel.NATIONAL ? [] : purview.value.regionIds,
    } : {}),
  }
}

function validate(): string | null {
  if (!props.referendum && form.electionId == null) return t('form.validation.pickElection')
  if (props.referendum && purview.value.scopeLevel !== ScopeLevel.NATIONAL && purview.value.regionIds.length === 0) {
    return t('form.referendum.pickArea')
  }
  if (!form.title.trim()) return t('form.validation.titleRequired')
  if (!form.summary.trim()) return t('form.validation.summaryRequired')
  if (!form.effectiveDate) return t('form.validation.effectiveRequired')
  return null
}

async function saveDraft() {
  const v = validate()
  if (v) { error.value = v; return }
  // Listed words: the summary is often official ballot language, so No keeps it as typed.
  const reword = await reviewText([
    { inputId: 'poll-title', get: () => form.title, set: (x: string) => { form.title = x } },
    { inputId: 'poll-summary', get: () => form.summary, set: (x: string) => { form.summary = x }, warnOnly: true }
  ])
  if (reword) { error.value = t('moderation.rewordFirst', { word: reword }); return }
  error.value = null; message.value = null; closeWarning.value = null
  submitting.value = true
  try {
    const res = draftId.value == null
      ? await axios.post('/api/polls/ballot-measures', payload())
      : await axios.put(`/api/polls/ballot-measures/${draftId.value}`, payload())
    draftId.value = res.data.id
    if (props.referendum) copies.value = res.data.copies ?? []
    message.value = t('form.draftSaved')
  } catch (e: any) {
    error.value = e?.response?.data?.message ?? t('form.saveFailed')
  } finally {
    submitting.value = false
  }
}

async function publish(confirmed = false) {
  // Always save first so in-memory edits (e.g. closeDate) are persisted
  // before the publish endpoint validates them.
  await saveDraft()
  if (draftId.value == null || error.value) return
  message.value = null
  if (!confirmed) closeWarning.value = null
  submitting.value = true
  try {
    await axios.post(
      `/api/polls/ballot-measures/${draftId.value}/publish`,
      null,
      { params: { confirmed } }
    )
    message.value = t('form.published')
    setTimeout(() => router.push('/creator/dashboard'), 600)
  } catch (e: any) {
    const msg: string = e?.response?.data?.message ?? ''
    if (msg.startsWith('close_date_short:')) {
      const iso = msg.substring('close_date_short:'.length)
      closeWarning.value = t('form.closeDateShort', { date: new Date(iso).toLocaleString() })
    } else {
      error.value = msg || t('form.publishFailed')
    }
  } finally {
    submitting.value = false
  }
}

onMounted(loadElections)
</script>

<template>
  <div data-component="ballot-measure-form" class="flex flex-col gap-4">
    <label class="flex flex-col gap-1 text-sm font-semibold text-slate-700">
      {{ referendum ? $t('form.referendum.parentElection') : $t('form.ballotMeasure.parentElection') }}
      <select
        v-model="form.electionId"
        :disabled="loadingElections"
        :required="!referendum"
        data-test="parent-election"
        class="rounded border border-slate-300 p-2 text-base font-normal focus:border-slate-500 focus:outline-none disabled:opacity-60"
      >
        <option :value="null" :disabled="!referendum">
          {{ loadingElections ? $t('common.loading') : (referendum ? $t('form.referendum.noParent') : $t('form.ballotMeasure.selectElection')) }}
        </option>
        <option v-for="e in elections" :key="e.id" :value="e.id">
          {{ e.title }} ({{ e.status }})
        </option>
      </select>
    </label>
    <p v-if="referendum" class="m-0 text-xs text-slate-500">{{ $t('form.referendum.parentHint') }}</p>
    <p v-else-if="!loadingElections && elections.length === 0" class="m-0 text-sm text-slate-500">
      {{ $t('form.ballotMeasure.noElections') }}
    </p>
    <ul v-if="referendum && copies.length" class="m-0 list-none p-0 text-sm text-slate-700" data-test="referendum-copies">
      <li class="text-xs font-semibold text-slate-600">{{ $t('form.referendum.copiedOnto') }}</li>
      <li v-for="c in copies" :key="c.id">
        <router-link :to="`/polls/election/${c.electionId}`" class="underline">{{ c.electionTitle }}</router-link>
        <span class="text-xs text-slate-500"> ({{ c.status }})</span>
      </li>
    </ul>

    <fieldset v-if="referendum" class="flex flex-col gap-2" data-test="referendum-area">
      <legend class="text-sm font-semibold text-slate-700">{{ $t('form.referendum.area') }}</legend>
      <p class="m-0 text-xs text-slate-500">{{ $t('form.referendum.areaHint') }}</p>
      <PurviewSetter :allowed-levels="REFERENDUM_LEVELS" :initial="initialPurview" v-model="purview" />
    </fieldset>

    <label class="flex flex-col gap-1 text-sm font-semibold text-slate-700">
      {{ $t('form.title') }}
      <input
        id="poll-title"
        v-model="form.title"
        maxlength="500"
        required
        class="rounded border border-slate-300 p-2 text-base font-normal focus:border-slate-500 focus:outline-none"
      />
    </label>

    <label class="flex flex-col gap-1 text-sm font-semibold text-slate-700">
      {{ $t('form.summary') }}
      <textarea
        id="poll-summary"
        v-model="form.summary"
        rows="4"
        required
        class="rounded border border-slate-300 p-2 text-base font-normal focus:border-slate-500 focus:outline-none"
      />
    </label>

    <div class="grid grid-cols-2 gap-3">
      <label class="flex flex-col gap-1 text-sm font-semibold text-slate-700">
        {{ $t('form.ballotMeasure.effectiveDate') }}
        <input
          v-model="form.effectiveDate"
          type="date"
          required
          class="rounded border border-slate-300 p-2 text-base font-normal focus:border-slate-500 focus:outline-none"
        />
      </label>
      <label class="flex flex-col gap-1 text-sm font-semibold text-slate-700">
        {{ $t('form.closeDateOptional') }}
        <input
          v-model="form.closeDate"
          type="datetime-local"
          class="rounded border border-slate-300 p-2 text-base font-normal focus:border-slate-500 focus:outline-none"
        />
      </label>
    </div>

    <p v-if="error" class="m-0 text-sm text-red-700">{{ error }}</p>
    <p v-if="message" class="m-0 text-sm text-green-700">{{ message }}</p>

    <div v-if="closeWarning" class="rounded-md border border-orange-400 bg-orange-50 p-4">
      <p class="mb-2 text-sm text-orange-900">{{ closeWarning }}</p>
      <div class="flex gap-2">
        <button
          type="button"
          @click="publish(true)"
          :disabled="submitting"
          class="rounded bg-slate-800 px-4 py-2 text-sm text-white hover:bg-slate-900 disabled:cursor-not-allowed disabled:opacity-60"
        >
          {{ $t('form.confirmPublish') }}
        </button>
        <button
          type="button"
          @click="closeWarning = null"
          :disabled="submitting"
          class="rounded border border-slate-300 bg-white px-4 py-2 text-sm hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-60"
        >
          {{ $t('form.cancel') }}
        </button>
      </div>
    </div>

    <div v-else class="flex gap-2">
      <button
        type="button"
        @click="saveDraft"
        :disabled="submitting"
        class="rounded border border-slate-300 bg-white px-4 py-2 text-sm hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-60"
      >
        {{ submitting ? $t('form.saving') : (draftId ? $t('form.saveChanges') : $t('form.saveDraft')) }}
      </button>
      <button
        type="button"
        @click="router.push('/creator/dashboard')"
        :disabled="submitting"
        class="rounded border border-slate-300 bg-white px-4 py-2 text-sm hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-60"
      >
        {{ $t('form.cancel') }}
      </button>
      <button
        v-if="!draftElection"
        type="button"
        @click="publish(false)"
        :disabled="submitting"
        class="rounded bg-slate-800 px-4 py-2 text-sm text-white hover:bg-slate-900 disabled:cursor-not-allowed disabled:opacity-60"
      >
        {{ $t('form.publish') }}
      </button>
      <button
        v-else
        type="button"
        data-test="back-to-election"
        @click="router.push(`/creator/polls/election/${draftElection.id}/edit`)"
        :disabled="submitting"
        class="rounded border border-slate-300 bg-white px-4 py-2 text-sm hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-60"
      >
        {{ $t('form.ballotMeasure.backToElection') }}
      </button>
    </div>
    <p v-if="draftElection" class="m-0 text-xs text-slate-500" data-test="goes-live-with-election">
      {{ $t('form.ballotMeasure.goesLiveWithElection', { title: draftElection.title }) }}
    </p>
  </div>
</template>
