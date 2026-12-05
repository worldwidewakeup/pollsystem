<script setup lang="ts">
// Voting on a referendum by itself (2026-12-05): yes or no, an optional
// comment (public if you choose), only for people who live in its area
// (nationwide = anyone). The same answers API as a ballot measure on a ballot.
import { computed, onMounted, reactive, ref } from 'vue'
import axios from 'axios'
import { useI18n } from 'vue-i18n'
import PublicCommentToggle from './PublicCommentToggle.vue'
import ReplaceWordDialog from './ReplaceWordDialog.vue'
import { useCommentModeration } from '../composables/useCommentModeration'
import { reviewText } from '../composables/useTextModeration'
import type { BallotMeasureDetail } from '@/types'

const props = defineProps<{ measure: BallotMeasureDetail; review?: boolean }>()
const { t } = useI18n()
const moderation = useCommentModeration()

interface MyResponse { hasResponse: boolean; response: boolean | null; comment: string | null; commentPublic: boolean }
const answer = reactive({ response: null as boolean | null, comment: '', commentPublic: false })
const had = ref(false)
const saving = ref(false)
const message = ref<string | null>(null)
const error = ref<string | null>(null)

const closed = computed(() => props.measure.status !== 'PUBLISHED' ||
  (!!props.measure.closeDate && new Date(props.measure.closeDate).getTime() <= Date.now()))
const readonly = computed(() => props.review || closed.value)

onMounted(async () => {
  try {
    const r = (await axios.get<MyResponse>(`/api/polls/ballot-measures/${props.measure.id}/responses/me`)).data
    if (r.hasResponse) {
      had.value = true
      answer.response = r.response
      answer.comment = r.comment ?? ''
      answer.commentPublic = r.commentPublic
    }
  } catch { /* not answered yet */ }
})

async function submit() {
  if (answer.response === null) { error.value = t('referendum.pickYesNo'); return }
  error.value = null
  message.value = null
  const entry = {
    inputId: `comment-m-${props.measure.id}`,
    get: () => answer.comment,
    set: (text: string) => { answer.comment = text },
    isPublic: () => answer.commentPublic,
    makePrivate: () => { answer.commentPublic = false },
  }
  const privateOnes = answer.commentPublic ? [] : [entry]
  await moderation.review([entry])
  const reword = await reviewText(privateOnes)
  if (reword) { error.value = t('moderation.rewordFirst', { word: reword }); return }
  saving.value = true
  try {
    await axios.post(`/api/polls/ballot-measures/${props.measure.id}/responses`, {
      response: answer.response, comment: answer.comment.trim() || null, commentPublic: answer.commentPublic,
    })
    had.value = true
    message.value = t('referendum.saved')
  } catch (e: any) {
    // 403: they live outside its area (or an admin switched it off there).
    error.value = e?.response?.data?.message ?? t('referendum.saveFailed')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="flex flex-col gap-3" data-component="referendum-response-form">
    <p class="m-0 text-xs font-semibold uppercase tracking-wide text-slate-500">{{ $t('referendum.label') }}</p>
    <h1 class="m-0 text-2xl font-semibold text-slate-800">{{ measure.title }}</h1>
    <p class="m-0 text-sm text-slate-600" data-test="referendum-area-label">
      {{ $t('referendum.areaLabel', { area: measure.areaLabel ?? '—' }) }}
    </p>
    <p class="m-0 text-xs text-slate-500">
      {{ $t('ballotMeasure.effectiveLabel') }} {{ new Date(measure.effectiveDate).toLocaleDateString() }}
      <template v-if="measure.closeDate">· {{ $t('ballotMeasure.closesLabel') }} {{ new Date(measure.closeDate).toLocaleString() }}</template>
    </p>
    <p class="m-0 whitespace-pre-wrap rounded-r bg-slate-50 p-3 text-sm text-slate-700 [border-left:3px_solid_#4299e1]">{{ measure.summary }}</p>

    <p v-if="closed && !review" class="m-0 text-sm text-slate-600">{{ $t('referendum.closed') }}</p>

    <fieldset :disabled="readonly" class="flex flex-col gap-2 rounded-md border border-slate-200 p-4">
      <legend class="sr-only">{{ measure.title }}</legend>
      <div class="flex gap-4">
        <label class="flex items-center gap-2 text-base text-slate-700">
          <input :id="`measure-${measure.id}-yes`" v-model="answer.response" type="radio" :name="`measure-${measure.id}`" :value="true" data-test="referendum-yes" />
          {{ $t('common.yes') }}
        </label>
        <label class="flex items-center gap-2 text-base text-slate-700">
          <input :id="`measure-${measure.id}-no`" v-model="answer.response" type="radio" :name="`measure-${measure.id}`" :value="false" data-test="referendum-no" />
          {{ $t('common.no') }}
        </label>
      </div>
      <template v-if="!readonly">
        <input
          :id="`comment-m-${measure.id}`"
          v-model="answer.comment"
          type="text"
          :placeholder="$t('common.comment')"
          :aria-label="`${$t('common.comment')}: ${measure.title}`"
          class="w-full rounded border border-slate-200 p-2 text-sm focus:border-slate-500 focus:outline-none"
        />
        <PublicCommentToggle :id="`comment-public-m-${measure.id}`" v-model="answer.commentPublic" />
      </template>
      <p v-else-if="answer.comment.trim()" class="m-0 text-sm italic text-slate-700">“{{ answer.comment }}”</p>
    </fieldset>

    <p v-if="error" class="m-0 text-sm text-red-700" role="alert" data-test="referendum-error">{{ error }}</p>
    <p v-if="message" class="m-0 text-sm text-green-700" data-test="referendum-saved">{{ message }}</p>
    <div v-if="!readonly" class="flex gap-2">
      <button type="button" data-test="referendum-submit" :disabled="saving"
        class="rounded bg-slate-800 px-4 py-2 text-sm text-white hover:bg-slate-900 disabled:opacity-60" @click="submit">
        {{ saving ? $t('form.saving') : (had ? $t('referendum.update') : $t('referendum.submit')) }}
      </button>
    </div>
    <p class="m-0 text-sm">
      <router-link :to="`/polls/ballot-measure/${measure.id}/results`" class="underline">{{ $t('referendum.results') }}</router-link>
    </p>
    <ReplaceWordDialog v-if="moderation.asking.value" :asking="moderation.asking.value" @answer="moderation.answer" />
  </div>
</template>
