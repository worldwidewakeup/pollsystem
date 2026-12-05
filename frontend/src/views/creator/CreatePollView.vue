<script setup lang="ts">
import { onMounted, ref } from 'vue'
import axios from 'axios'
import { useI18n } from 'vue-i18n'
import { POLL_TYPE, type PollType } from '@/types'
import QuestionnaireForm from '@/components/QuestionnaireForm.vue'
import ElectionForm from '@/components/ElectionForm.vue'
import BallotMeasureForm from '@/components/BallotMeasureForm.vue'

const { t } = useI18n()

const pollTypes = ref<PollType[]>([])
const selected = ref<PollType | null>(null)
const template = ref<unknown>(null)
const error = ref<string | null>(null)

onMounted(async () => {
  try {
    const res = await axios.get<PollType[]>('/api/poll-types')
    pollTypes.value = res.data
  } catch (e: any) {
    error.value = e?.response?.data?.message ?? t('creator.createPoll.loadFailed')
  }
})

async function pickType(pt: PollType) {
  selected.value = pt
  template.value = null
  try {
    const res = await axios.get(`/api/poll-types/${pt.id}/template`)
    template.value = res.data
  } catch {
    // template optional in UI for now
  }
}

function reset() {
  selected.value = null
  template.value = null
}
</script>

<template>
  <div class="mx-auto max-w-3xl py-8">
    <h1 class="mb-4 text-2xl font-semibold text-slate-800">{{ $t('creator.createPoll.heading') }}</h1>

    <p v-if="error" class="text-sm text-red-700">{{ error }}</p>

    <section v-if="!selected">
      <h2 class="mb-3 text-lg font-semibold text-slate-700">{{ $t('creator.createPoll.chooseType') }}</h2>
      <div class="grid gap-3 sm:grid-cols-[repeat(auto-fit,minmax(200px,1fr))]">
        <button
          v-for="pt in pollTypes"
          :key="pt.id"
          @click="pickType(pt)"
          class="rounded-lg border-2 border-slate-200 bg-white px-4 py-6 transition-colors hover:border-slate-800"
        >
          <strong class="font-semibold text-slate-800">{{ pt.name }}</strong>
        </button>
      </div>
    </section>

    <section v-else>
      <div class="mb-4 flex items-center justify-between">
        <h2 class="m-0 text-lg font-semibold text-slate-700">{{ selected.name }}</h2>
        <button
          @click="reset"
          class="text-sm text-slate-800 underline"
        >{{ $t('creator.createPoll.changeType') }}</button>
      </div>

      <QuestionnaireForm
        v-if="selected.pollType === POLL_TYPE.QUESTIONNAIRE"
        :poll-type-id="selected.id"
      />

      <ElectionForm
        v-else-if="selected.pollType === POLL_TYPE.ELECTION"
        :poll-type-id="selected.id"
      />

      <BallotMeasureForm
        v-else-if="selected.pollType === POLL_TYPE.BALLOT_MEASURE"
        :poll-type-id="selected.id"
      />

      <!-- A referendum (2026-12-05): a ballot measure with its own area, voted on by itself. -->
      <BallotMeasureForm
        v-else-if="selected.pollType === POLL_TYPE.REFERENDUM"
        :poll-type-id="selected.id"
        referendum
      />

      <div v-else class="rounded-md border border-orange-400 bg-orange-50 p-4">
        <p class="m-0 text-sm text-slate-700">
          {{ $t('creator.createPoll.unsupportedTypePre') }} <strong class="font-semibold">{{ selected.name }}</strong> {{ $t('creator.createPoll.unsupportedTypePost') }}
        </p>
      </div>
    </section>
  </div>
</template>
