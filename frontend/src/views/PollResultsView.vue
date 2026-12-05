<script setup lang="ts">
import { stateMapFor } from '@/stateMaps'
import ScrollEnds from '@/components/ScrollEnds.vue'
import PublicCommentsList from '../components/PublicCommentsList.vue'
import RankedRaceResults, { type RankedRace } from '@/components/RankedRaceResults.vue'
import BallotPartResults, { type BallotPart } from '../components/BallotPartResults.vue'
import { useAppearance } from '@/composables/useAppearance'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import axios from 'axios'


const { t } = useI18n()
const appearance = useAppearance()

interface QuestionResultDto {
  questionId: number
  text: string
  /** Raw counts: supers only. */
  totalResponses: number | null
  byAnswer: Record<string, number> | null
  /** Rounded percentage per answer, for everyone. */
  byAnswerPct: Record<string, number>
  /** Public comments, anonymous; same privacy steps as the numbers. */
  comments?: string[]
}
interface QuestionnaireResultsDto {
  questionnaireId: number
  title: string
  totalRespondents: number | null
  perQuestion: QuestionResultDto[]
  filterApplied: Record<string, string> | null
  suppressed: boolean
  suppressionMessage: string | null
  /** Where the poll is for: its purview level and places (empty when nationwide). */
  purviewLevel: 'NATIONAL' | 'STATE' | 'COUNTY' | 'ZIP'
  purviewAreas: string[]
  /** Small-poll privacy: HIDDEN (< minimum respondents), STEPPED (public, every `step`), LIVE (super). */
  visibility: { mode: 'HIDDEN' | 'STEPPED' | 'LIVE'; respondentsSoFar: number; minimum: number; step: number; groupMinimum?: number }
  /** Respondents inside / outside the purview; null = withheld (a small group). */
  purviewCounts?: { inside: number | null; outside: number | null }
}

interface CandidateResultDto {
  candidateId: number
  name: string
  affiliation: string
  officeName: string
  /** Raw counts: supers only. */
  yes: number | null
  no: number | null
  total: number | null
  yesPct: number
  noPct: number
  comments?: string[]
}
interface ElectionResultsDto {
  electionId: number
  title: string
  totalRespondents: number | null
  perCandidate: CandidateResultDto[]
  filterApplied: Record<string, string> | null
  suppressed: boolean
  suppressionMessage: string | null
  /** Where the poll is for: its purview level and places (empty when nationwide). */
  purviewLevel: 'NATIONAL' | 'STATE' | 'COUNTY' | 'ZIP'
  purviewAreas: string[]
  /** Small-poll privacy: HIDDEN (< minimum respondents), STEPPED (public, every `step`), LIVE (super). */
  visibility: { mode: 'HIDDEN' | 'STEPPED' | 'LIVE'; respondentsSoFar: number; minimum: number; step: number; groupMinimum?: number }
  /** Respondents inside / outside the purview; null = withheld (a small group). */
  purviewCounts?: { inside: number | null; outside: number | null }
  /** The rest of the ballot: included elections and every ballot measure on it. */
  includedElectionIds?: number[]
  ballotMeasureIds?: number[]
  /** Ranked-choice races (V44), round by round. */
  rankedRaces?: RankedRace[]
}

interface BallotMeasureResultsDto {
  measureId: number
  comments?: string[]
  title: string
  totalRespondents: number | null
  yes: number | null
  no: number | null
  yesPct: number
  noPct: number
  filterApplied: Record<string, string> | null
  suppressed: boolean
  suppressionMessage: string | null
  /** Where the poll is for: its purview level and places (empty when nationwide). */
  purviewLevel: 'NATIONAL' | 'STATE' | 'COUNTY' | 'ZIP'
  purviewAreas: string[]
  /** Small-poll privacy: HIDDEN (< minimum respondents), STEPPED (public, every `step`), LIVE (super). */
  visibility: { mode: 'HIDDEN' | 'STEPPED' | 'LIVE'; respondentsSoFar: number; minimum: number; step: number; groupMinimum?: number }
  /** Respondents inside / outside the purview; null = withheld (a small group). */
  purviewCounts?: { inside: number | null; outside: number | null }
}

const route = useRoute()
const type = computed(() => String(route.params.type))
// A district ballot's results: its own race, then the rest of the ballot (the
// statewide election it includes, V37, and every ballot measure), each with
// the same filters and its own small-poll privacy.
const ballotParts = ref<BallotPart[]>([])
async function loadBallotParts(own: ElectionResultsDto, params: Record<string, string>) {
  const forId = id.value
  try {
    const parts: BallotPart[] = []
    for (const i of own.includedElectionIds ?? []) {
      const r = (await axios.get<ElectionResultsDto>(`/api/polls/elections/${i}/results`, { params })).data
      parts.push({ key: `e${i}`, title: r.title, visibility: r.visibility, suppressed: r.suppressed, suppressionMessage: r.suppressionMessage, perCandidate: r.perCandidate, rankedRaces: r.rankedRaces ?? [] })
    }
    for (const m of own.ballotMeasureIds ?? []) {
      const r = (await axios.get<BallotMeasureResultsDto>(`/api/polls/ballot-measures/${m}/results`, { params })).data
      parts.push({ key: `m${m}`, title: r.title, visibility: r.visibility, suppressed: r.suppressed, suppressionMessage: r.suppressionMessage, measure: r })
    }
    if (id.value === forId) ballotParts.value = parts
  } catch { /* the ballot's own results still show */ }
}
const id = computed(() => Number(route.params.id))

const qData = ref<QuestionnaireResultsDto | null>(null)
const eData = ref<ElectionResultsDto | null>(null)
// A midterm or presidential ballot links to its state's map for its cycle (/maps/WA?year=2026).
const stateMap = computed(() => stateMapFor(eData.value?.title))
const bData = ref<BallotMeasureResultsDto | null>(null)
const loading = ref(false)
const error = ref<string | null>(null)
// Two purview groups; both on = every respondent (the default). Turning one
// off narrows the aggregate to the other group (within- or outside-purview).
const withinPurview = ref(true)
const outsidePurview = ref(true)

const isSupported = computed(
  () => type.value === 'questionnaire' || type.value === 'election' || type.value === 'ballot-measure'
)

const data = computed<{
  title: string
  totalRespondents: number | null
  filterApplied: Record<string, string> | null
  suppressed: boolean
  suppressionMessage: string | null
  /** Where the poll is for: its purview level and places (empty when nationwide). */
  purviewLevel: 'NATIONAL' | 'STATE' | 'COUNTY' | 'ZIP'
  purviewAreas: string[]
  /** Small-poll privacy: HIDDEN (< minimum respondents), STEPPED (public, every `step`), LIVE (super). */
  visibility: { mode: 'HIDDEN' | 'STEPPED' | 'LIVE'; respondentsSoFar: number; minimum: number; step: number; groupMinimum?: number }
  /** Respondents inside / outside the purview; null = withheld (a small group). */
  purviewCounts?: { inside: number | null; outside: number | null }
} | null>(() => {
  if (type.value === 'questionnaire') return qData.value
  if (type.value === 'election') return eData.value
  if (type.value === 'ballot-measure') return bData.value
  return null
})

async function load() {
  if (!isSupported.value) return
  loading.value = true
  error.value = null
  try {
    const params: Record<string, string> = {}
    if (!withinPurview.value) params.withinPurview = 'false'
    if (!outsidePurview.value) params.outsidePurview = 'false'
    if (type.value === 'questionnaire') {
      const res = await axios.get<QuestionnaireResultsDto>(
        `/api/polls/questionnaires/${id.value}/results`,
        { params }
      )
      qData.value = res.data
      eData.value = null
      bData.value = null
    } else if (type.value === 'election') {
      const res = await axios.get<ElectionResultsDto>(
        `/api/polls/elections/${id.value}/results`,
        { params }
      )
      eData.value = res.data
      qData.value = null
      bData.value = null
      ballotParts.value = []
      void loadBallotParts(res.data, params)
    } else {
      const res = await axios.get<BallotMeasureResultsDto>(
        `/api/polls/ballot-measures/${id.value}/results`,
        { params }
      )
      bData.value = res.data
      qData.value = null
      eData.value = null
    }
  } catch (e: any) {
    error.value = e?.response?.status === 404
      ? t('results.poll404')
      : (e?.response?.data?.message ?? t('results.loadFailed'))
  } finally {
    loading.value = false
  }
}



const groupedCandidates = computed(() => {
  if (!eData.value) return [] as Array<[string, CandidateResultDto[]]>
  const map = new Map<string, CandidateResultDto[]>()
  // Ranked-choice races show their rounds instead (RankedRaceResults).
  const ranked = new Set((eData.value.rankedRaces ?? []).map(r => r.officeName))
  for (const c of eData.value.perCandidate.filter(c => !ranked.has(c.officeName))) {
    const list = map.get(c.officeName) ?? []
    list.push(c)
    map.set(c.officeName, list)
  }
  return Array.from(map.entries())
})

// "Nationwide", or the first few places and "+N more".
const purviewArea = computed(() => {
  const d = data.value
  if (!d || d.purviewLevel === 'NATIONAL' || d.purviewAreas.length === 0) return t('results.nationwide')
  const shown = d.purviewAreas.slice(0, 5).join(', ')
  return d.purviewAreas.length > 5 ? `${shown} ${t('results.moreAreas', { n: d.purviewAreas.length - 5 })}` : shown
})

const mode = computed(() => data.value?.visibility?.mode ?? 'STEPPED')
const isLive = computed(() => mode.value === 'LIVE')
/** Bar label: "67%", or for a super "4 · 67%". */
function barLabel(percent: number, count: number | null | undefined): string {
  return isLive.value && count != null ? `${count} · ${percent}%` : `${percent}%`
}

watch([id, type], load, { immediate: false })
onMounted(load)

/** A purview checkbox's count: the number, or "fewer than k" when withheld (a small group). */
function purviewCount(n: number | null): string {
  return n === null ? t('results.countWithheld', { n: data.value?.visibility.groupMinimum ?? data.value?.visibility.minimum ?? 4 }) : String(n)
}
</script>

<template>
  <div class="mx-auto max-w-3xl py-8">
    <div v-if="!isSupported" class="rounded-md border border-orange-400 bg-orange-50 p-4">
      <h1 class="mb-2 text-xl font-semibold text-slate-800">{{ $t('results.heading') }}</h1>
      <p class="text-sm text-slate-700">
        {{ $t('results.unsupportedPre') }} <strong class="font-semibold">{{ type }}</strong> {{ $t('results.unsupportedPost') }}
      </p>
    </div>

    <template v-else>
      <h1 v-if="data" class="mb-1 text-2xl font-semibold text-slate-800">
        {{ $t('results.headingFor', { title: data.title }) }}
      </h1>
      <p v-if="data" class="mb-4 text-sm text-slate-600" data-test="purview-area">
        {{ $t('results.purviewArea', { area: purviewArea }) }}
      </p>
      <p v-if="stateMap" class="-mt-3 mb-1 text-sm">
        <router-link :to="`/maps/${stateMap.code}?year=${stateMap.year}`" class="underline" data-test="state-map-link">{{ $t('stateMap.link', { state: stateMap.name }) }}</router-link>
      </p>
      <!-- Where respondents live (2026-12-04), with the two purview checkboxes as they are now. -->
      <p v-if="data" class="mb-4 text-sm" :class="stateMap ? '' : '-mt-3'">
        <router-link
          :to="{ path: `/polls/${type}/${id}/results/map`, query: { within: withinPurview ? '1' : '0', outside: outsidePurview ? '1' : '0' } }"
          class="underline"
          data-test="respondent-map-link"
        >{{ $t('respondentMap.link') }}</router-link>
      </p>
      <h1 v-else class="mb-4 text-2xl font-semibold text-slate-800">{{ $t('results.heading') }}</h1>

      <p v-if="error" class="text-sm text-red-700">{{ error }}</p>
      <p v-if="loading" class="text-sm text-slate-600">{{ $t('common.loading') }}</p>

      <!-- Purview split. Both boxes on (default) = every respondent. Unchecking
           one narrows the aggregate to the other group; each toggle re-fetches so
           k-anonymity is applied to the shown group. -->
      <div v-if="data && mode !== 'HIDDEN'" class="mb-3 rounded-md border border-slate-200 bg-slate-50 p-3 text-sm text-slate-700">
        <p class="m-0">{{ $t('results.purviewNote') }}</p>
        <p class="m-0 mt-1 text-xs text-slate-500">{{ $t('results.purviewUsOnly') }}</p>
        <label class="mt-2 flex items-center gap-2 font-semibold text-slate-700">
          <input v-model="withinPurview" type="checkbox" @change="load" class="h-4 w-4" />
          {{ $t('results.withinPurview') }}
          <span v-if="data.purviewCounts" class="font-normal text-slate-500" data-test="within-count">({{ purviewCount(data.purviewCounts.inside) }})</span>
        </label>
        <label class="mt-1 flex items-center gap-2 font-semibold text-slate-700">
          <input v-model="outsidePurview" type="checkbox" @change="load" class="h-4 w-4" />
          {{ $t('results.outsidePurview') }}
          <span v-if="data.purviewCounts" class="font-normal text-slate-500" data-test="outside-count">({{ purviewCount(data.purviewCounts.outside) }})</span>
        </label>
      </div>


      <!-- Small-poll privacy: a caption for everyone but supers; nothing until the minimum. -->
      <div v-if="data && !isLive" class="mb-4 rounded-md border border-slate-200 bg-slate-50 p-3 text-sm text-slate-700" data-test="privacy-caption">
        <!-- A minimum of 1 (launch): results are live, only narrowed groups have a minimum. -->
        {{ data.visibility.minimum <= 1
          ? $t('results.privacyLive', { g: data.visibility.groupMinimum ?? 4 })
          : type === 'questionnaire'
            ? $t('results.privacyAnswered', { k: data.visibility.minimum, step: data.visibility.step })
            : $t('results.privacyVoted', { k: data.visibility.minimum, step: data.visibility.step }) }}
      </div>
      <p v-if="data && isLive" class="mb-4 text-xs font-semibold" :class="appearance.theme === 'dark' ? 'text-fuchsia-400' : 'text-violet-800'" data-test="live-note">{{ $t('results.superLive') }}</p>

      <ScrollEnds>
      <div v-if="data && mode === 'HIDDEN'" class="rounded-md border border-slate-200 p-4 text-sm text-slate-600" data-test="hidden">
        {{ $t('results.soFar', { n: data.visibility.respondentsSoFar }, data.visibility.respondentsSoFar) }}
      </div>

      <div
        v-else-if="data?.suppressed"
        class="rounded-md border border-orange-400 bg-orange-50 p-4"
      >
        <p class="m-0 text-sm text-orange-900">{{ data.suppressionMessage }}</p>
      </div>

      <template v-else-if="data">
        <p v-if="isLive || data.filterApplied" class="m-0 text-sm text-slate-500">
          <span v-if="isLive">{{ $t('results.respondents', { n: data.totalRespondents }) }}</span>
          <span v-if="data.filterApplied">
            <template v-if="isLive"> · </template>{{ $t('results.filterPrefix') }} {{ Object.entries(data.filterApplied).map(([k, v]) => `${k}=${v}`).join(', ') }}
          </span>
        </p>

        <!-- Questionnaire results -->
        <template v-if="qData">
          <section
            v-for="q in qData.perQuestion"
            :key="q.questionId"
            class="mt-4 rounded-md border border-slate-200 p-4"
          >
            <h3 class="mb-1 text-base font-semibold text-slate-700">{{ q.text }}</h3>
            <p v-if="isLive" class="m-0 text-sm text-slate-500">{{ $t('results.responseCount', { n: q.totalResponses }) }}</p>
            <table v-if="Object.keys(q.byAnswerPct).length > 0" class="mt-2 w-full border-collapse">
              <tbody>
                <tr v-for="[answer, percent] in Object.entries(q.byAnswerPct)" :key="answer">
                  <td class="py-1 pr-3 align-middle font-mono text-sm" style="width: 30%">{{ answer }}</td>
                  <td class="rounded bg-slate-100 py-1 align-middle">
                      <div
                        class="rounded bg-sky-500 px-2 py-0.5 text-xs font-medium text-[#000] [-webkit-text-stroke:0.3px_currentColor] whitespace-nowrap"
                        style="min-width: 2.5rem"
                        :style="{ width: `${percent}%` }"
                      >{{ barLabel(percent, q.byAnswer?.[answer]) }}</div>
                    </td>
                </tr>
              </tbody>
            </table>
            <p v-else class="m-0 mt-1 text-sm text-slate-500">{{ $t('results.noResponsesYet') }}</p>
            <PublicCommentsList :comments="q.comments ?? []" />
          </section>
        </template>

        <!-- Ballot measure results -->
        <template v-if="bData">
          <section class="mt-4 rounded-md border border-slate-200 p-4">
            <table v-if="bData.yesPct + bData.noPct > 0" class="w-full border-collapse">
              <tbody>
                <tr>
                  <td class="py-1 pr-3 align-middle font-mono text-sm" style="width: 30%">{{ $t('common.yes') }}</td>
                  <td class="rounded bg-slate-100 py-1 align-middle">
                      <div
                        class="rounded bg-sky-500 px-2 py-0.5 text-xs font-medium text-[#000] [-webkit-text-stroke:0.3px_currentColor] whitespace-nowrap"
                        style="min-width: 2.5rem"
                        :style="{ width: `${bData.yesPct}%` }"
                      >{{ barLabel(bData.yesPct, bData.yes) }}</div>
                    </td>
                </tr>
                <tr>
                  <td class="py-1 pr-3 align-middle font-mono text-sm" style="width: 30%">{{ $t('common.no') }}</td>
                  <td class="rounded bg-slate-100 py-1 align-middle">
                      <div
                        class="rounded bg-sky-500 px-2 py-0.5 text-xs font-medium text-[#000] [-webkit-text-stroke:0.3px_currentColor] whitespace-nowrap"
                        style="min-width: 2.5rem"
                        :style="{ width: `${bData.noPct}%` }"
                      >{{ barLabel(bData.noPct, bData.no) }}</div>
                    </td>
                </tr>
              </tbody>
            </table>
            <p v-else class="m-0 text-sm text-slate-500">{{ $t('results.noVotesYet') }}</p>
            <PublicCommentsList :comments="bData.comments ?? []" />
          </section>
        </template>

        <!-- Election results -->
        <template v-if="eData">
          <RankedRaceResults
            v-for="race in eData.rankedRaces ?? []"
            :key="`ranked-${race.officeId}`"
            :race="race"
            :comments="Object.fromEntries(eData.perCandidate.map(c => [c.candidateId, c.comments ?? []]))"
          />
          <section
            v-for="[officeName, group] in groupedCandidates"
            :key="officeName"
            class="mt-4 rounded-md border border-slate-200 p-4"
          >
            <h3 class="mb-1 text-base font-semibold text-slate-700">{{ officeName }}</h3>
            <div
              v-for="c in group"
              :key="c.candidateId"
              class="border-b border-slate-100 py-3 last:border-b-0"
            >
              <div class="mb-1 flex flex-col">
                <strong class="font-semibold text-slate-800">{{ c.name }}</strong>
                <span class="text-sm text-slate-600">{{ c.affiliation }}</span>
              </div>
              <table v-if="c.yesPct + c.noPct > 0" class="mt-2 w-full border-collapse">
                <tbody>
                  <tr>
                    <td class="py-1 pr-3 align-middle font-mono text-sm" style="width: 30%">{{ $t('common.yes') }}</td>
                    <td class="rounded bg-slate-100 py-1 align-middle">
                      <div
                        class="rounded bg-sky-500 px-2 py-0.5 text-xs font-medium text-[#000] [-webkit-text-stroke:0.3px_currentColor] whitespace-nowrap"
                        style="min-width: 2.5rem"
                        :style="{ width: `${c.yesPct}%` }"
                      >{{ barLabel(c.yesPct, c.yes) }}</div>
                    </td>
                  </tr>
                  <tr>
                    <td class="py-1 pr-3 align-middle font-mono text-sm" style="width: 30%">{{ $t('common.no') }}</td>
                    <td class="rounded bg-slate-100 py-1 align-middle">
                      <div
                        class="rounded bg-sky-500 px-2 py-0.5 text-xs font-medium text-[#000] [-webkit-text-stroke:0.3px_currentColor] whitespace-nowrap"
                        style="min-width: 2.5rem"
                        :style="{ width: `${c.noPct}%` }"
                      >{{ barLabel(c.noPct, c.no) }}</div>
                    </td>
                  </tr>
                </tbody>
              </table>
              <p v-else class="m-0 text-sm text-slate-500">{{ $t('results.noVotesYet') }}</p>
              <PublicCommentsList :comments="c.comments ?? []" />
            </div>
          </section>
        </template>
      </template>

      <template v-if="eData && ballotParts.length">
        <h2 class="mb-0 mt-8 text-lg font-semibold text-slate-800" data-test="also-on-ballot">{{ $t('results.alsoOnBallot') }}</h2>
        <BallotPartResults v-for="p in ballotParts" :key="p.key" :part="p" />
      </template>
      </ScrollEnds>
    </template>
  </div>
</template>
