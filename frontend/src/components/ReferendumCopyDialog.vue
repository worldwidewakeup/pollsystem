<script setup lang="ts">
// "Add to an election…" for a referendum (2026-12-05): copies it onto one of
// your elections as a draft ballot measure with 0 votes. The referendum and its
// votes stay as they are; it can be copied onto each election once.
import { computed, onMounted, ref } from 'vue'
import axios from 'axios'
import { useI18n } from 'vue-i18n'
import type { BallotMeasureDetail } from '@/types'

const props = defineProps<{ referendumId: number; title: string }>()
const emit = defineEmits<{ (e: 'close'): void; (e: 'copied', copy: BallotMeasureDetail): void }>()
const { t } = useI18n()

interface ElectionRow { id: number; type: string; title: string; status: string }
const elections = ref<ElectionRow[]>([])
const detail = ref<BallotMeasureDetail | null>(null)
const picked = ref<number | null>(null)
const loading = ref(true)
const busy = ref(false)
const error = ref<string | null>(null)
const done = ref<BallotMeasureDetail | null>(null)

onMounted(async () => {
  try {
    const [polls, ref_] = await Promise.all([
      axios.get<ElectionRow[]>('/api/creator/polls'),
      axios.get<BallotMeasureDetail>(`/api/polls/ballot-measures/${props.referendumId}`),
    ])
    detail.value = ref_.data
    elections.value = polls.data.filter(p => p.type === 'Election' && p.status !== 'ARCHIVED')
  } catch (e: any) {
    error.value = e?.response?.data?.message ?? t('referendumCopy.loadFailed')
  } finally {
    loading.value = false
  }
})

const already = computed(() => new Set((detail.value?.copies ?? []).map(c => c.electionId)))
const choices = computed(() => elections.value.filter(e => !already.value.has(e.id)))

async function copy() {
  if (picked.value == null) return
  busy.value = true
  error.value = null
  try {
    const res = await axios.post<BallotMeasureDetail>(`/api/polls/ballot-measures/${props.referendumId}/copy-to-election`, null,
      { params: { electionId: picked.value } })
    done.value = res.data
    emit('copied', res.data)
  } catch (e: any) {
    error.value = e?.response?.data?.message ?? t('referendumCopy.failed')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div role="dialog" aria-modal="true" data-test="referendum-copy-dialog"
    class="fixed inset-0 z-50 flex items-center justify-center bg-black/40 p-4" @click.self="emit('close')">
    <div class="w-full max-w-lg rounded-md bg-white p-4 shadow-lg">
      <strong class="mb-1 block text-sm text-slate-800">{{ $t('referendumCopy.heading', { title }) }}</strong>
      <p class="m-0 mb-3 text-xs text-slate-600">{{ $t('referendumCopy.explain') }}</p>

      <p v-if="loading" class="text-sm text-slate-600">{{ $t('common.loading') }}</p>
      <template v-else-if="done">
        <p class="m-0 mb-3 text-sm text-green-700" data-test="referendum-copied">{{ $t('referendumCopy.done', { election: done.electionTitle }) }}</p>
        <div class="flex justify-end gap-2">
          <router-link :to="`/creator/polls/ballot-measure/${done.id}/edit`" class="rounded border border-slate-300 px-3 py-1 text-sm hover:bg-slate-50">
            {{ $t('referendumCopy.editCopy') }}
          </router-link>
          <button type="button" class="rounded bg-slate-800 px-4 py-1.5 text-sm text-white hover:bg-slate-900" @click="emit('close')">{{ $t('common.close') }}</button>
        </div>
      </template>
      <template v-else>
        <ul v-if="detail?.copies.length" class="m-0 mb-3 list-none p-0 text-sm text-slate-700">
          <li class="text-xs font-semibold text-slate-600">{{ $t('form.referendum.copiedOnto') }}</li>
          <li v-for="c in detail.copies" :key="c.id">{{ c.electionTitle }} <span class="text-xs text-slate-500">({{ c.status }})</span></li>
        </ul>
        <label class="mb-3 flex flex-col gap-1 text-sm font-semibold text-slate-700">
          {{ $t('referendumCopy.pick') }}
          <select v-model="picked" data-test="referendum-copy-election"
            class="rounded border border-slate-300 p-2 text-sm font-normal text-slate-900 focus:border-slate-500 focus:outline-none">
            <option :value="null" disabled>{{ choices.length ? $t('form.ballotMeasure.selectElection') : $t('referendumCopy.none') }}</option>
            <option v-for="e in choices" :key="e.id" :value="e.id">{{ e.title }} ({{ e.status }})</option>
          </select>
        </label>
        <p v-if="error" class="m-0 mb-2 text-xs text-red-700">{{ error }}</p>
        <div class="flex justify-end gap-2">
          <button type="button" class="rounded border border-slate-300 px-3 py-1 text-sm hover:bg-slate-50" @click="emit('close')">{{ $t('common.cancel') }}</button>
          <button type="button" data-test="referendum-copy-confirm" :disabled="picked == null || busy"
            class="rounded bg-slate-800 px-4 py-1.5 text-sm text-white hover:bg-slate-900 disabled:opacity-50" @click="copy">
            {{ busy ? $t('common.saving') : $t('referendumCopy.copy') }}
          </button>
        </div>
      </template>
    </div>
  </div>
</template>
