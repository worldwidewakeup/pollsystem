<script setup lang="ts">
import { onMounted, ref } from 'vue'
import axios from 'axios'
import { reviewText } from '@/composables/useTextModeration'
import { useI18n } from 'vue-i18n'
import { GRANT_LEVELS, ScopeLevel, type PollType, type Purview } from '@/types'
import PurviewSetter from '@/components/PurviewSetter.vue'

const { t } = useI18n()

const pollTypes = ref<PollType[]>([])
const selectedPollTypeIds = ref<number[]>([])
const purview = ref<Purview>({ scopeLevel: ScopeLevel.STATE, regionIds: [], zipcodes: [] })
const reason = ref('')

const submitting = ref(false)
const submitted = ref(false)
const error = ref<string | null>(null)

onMounted(async () => {
  try {
    const res = await axios.get<PollType[]>('/api/poll-types')
    pollTypes.value = res.data
  } catch {
    pollTypes.value = [
      { id: 1, pollType: 1, name: 'Election' },
      { id: 2, pollType: 2, name: 'Questionnaire' },
      { id: 3, pollType: 3, name: 'Ballot Measure' },
      { id: 4, pollType: 4, name: 'Referendum' }
    ]
  }
})

function scopeIncomplete(): boolean {
  const p = purview.value
  if (p.scopeLevel === ScopeLevel.NATIONAL) return false
  if (p.scopeLevel === ScopeLevel.ZIP) return p.zipcodes.length === 0
  return p.regionIds.length === 0 // STATE / COUNTY
}

async function onSubmit() {
  error.value = null
  if (selectedPollTypeIds.value.length === 0) {
    error.value = t('creatorRequest.errorNoPollType')
    return
  }
  if (scopeIncomplete()) {
    error.value = t('creatorRequest.errorNoScope')
    return
  }
  const reword = await reviewText([{ inputId: 'request-reason', get: () => reason.value, set: (x: string) => { reason.value = x } }])
  if (reword) { error.value = t('moderation.rewordFirst', { word: reword }); return }
  submitting.value = true
  try {
    await axios.post('/api/creator-requests', {
      pollTypeIds: selectedPollTypeIds.value,
      scopeLevel: purview.value.scopeLevel,
      regionIds: purview.value.regionIds,
      zipcodes: purview.value.zipcodes,
      reason: reason.value.trim()
    })
    submitted.value = true
  } catch (e: any) {
    error.value = e?.response?.data?.message ?? t('creatorRequest.errorSubmission')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div data-component="creator-request-view" class="mx-auto max-w-3xl py-8">
    <h1 class="mb-4 text-2xl font-semibold text-slate-800">{{ $t('creatorRequest.heading') }}</h1>

    <div
      v-if="submitted"
      class="rounded-md border border-green-200 bg-green-50 p-4 text-green-900"
    >
      <p class="m-0">
        {{ $t('creatorRequest.submitted') }}
      </p>
    </div>

    <form v-else @submit.prevent="onSubmit" class="flex flex-col gap-5">
      <p class="m-0 text-slate-600">
        {{ $t('creatorRequest.intro') }}
      </p>

      <fieldset class="rounded-md border border-slate-200 p-4">
        <legend class="px-2 text-sm font-semibold text-slate-700">{{ $t('common.geoScope') }}</legend>
        <!-- Access is granted statewide or nationwide only. -->
        <PurviewSetter v-model="purview" :allowed-levels="GRANT_LEVELS" :initial="purview" />
      </fieldset>

      <fieldset class="rounded-md border border-slate-200 p-4">
        <legend class="px-2 text-sm font-semibold text-slate-700">{{ $t('creatorRequest.pollTypes') }}</legend>
        <div class="grid gap-1 sm:grid-cols-[repeat(auto-fill,minmax(200px,1fr))]">
          <label
            v-for="pt in pollTypes"
            :key="pt.id"
            class="flex items-center gap-2 text-sm"
          >
            <input type="checkbox" :value="pt.id" v-model="selectedPollTypeIds" />
            {{ pt.name }}
          </label>
        </div>
      </fieldset>

      <fieldset class="rounded-md border border-slate-200 p-4">
        <legend class="px-2 text-sm font-semibold text-slate-700">{{ $t('creatorRequest.reasonLabel') }}</legend>
        <textarea
          id="request-reason"
          v-model="reason"
          rows="5"
          maxlength="2000"
          :placeholder="$t('creatorRequest.reasonPlaceholder')"
          class="w-full resize-y rounded border border-slate-300 p-2 text-base focus:border-slate-500 focus:outline-none"
        />
      </fieldset>

      <p v-if="error" class="m-0 text-sm text-red-700">{{ error }}</p>
      <button
        type="submit"
        :disabled="submitting"
        class="self-start rounded bg-slate-800 px-5 py-2 text-base text-white hover:bg-slate-900 disabled:cursor-not-allowed disabled:opacity-60"
      >
        {{ submitting ? $t('creatorRequest.submitting') : $t('creatorRequest.submit') }}
      </button>
    </form>
  </div>
</template>
