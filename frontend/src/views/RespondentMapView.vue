<script setup lang="ts">
// Where a poll's respondents live (decided 2026-12-04): a US map with a bubble
// per state, and per county once zoomed into a state; the bigger the bubble,
// the more respondents (area grows with the count). Since 2026-12-05 it also
// shows how each place voted (the results page's Finder went away): a toggle
// at the top switches the bubbles' labels between Number and Percent of the
// votes, or Locations (just how many voted there); clicking a bubble shows
// that place's numbers and percentages. Elections pick a race (votes by party),
// questionnaires a question; measures show Yes/No. The numbers come from /api/polls/{type}/{id}/results/map,
// which uses the results page's own answers, filters and minimum group size:
// places under the minimum are folded into their state, or not shown.
// The map is us-atlas (public-domain Census boundaries), already laid out at
// 975×610 with Alaska and Hawaii inset, loaded only on this page.
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import axios from 'axios'
import { geoPath } from 'd3-geo'
import { feature, mesh } from 'topojson-client'
import type { Feature, Geometry } from 'geojson'

interface MapCounty { fips: string; name: string; count: number; votes: number[] }
interface MapState { fips: string; initial: string; name: string; count: number; counties: MapCounty[]; votes: number[] }
interface RespondentMap {
  mode: 'HIDDEN' | 'SUPPRESSED' | 'STEPPED' | 'LIVE'
  groupMinimum: number
  respondents: number
  notShown: number
  states: MapState[]
  focusStates: string[]
  /** Parties in the chosen race, or "yes"/"no". Each place's votes line up with these. */
  options: string[]
  /** Races (elections) or questions (questionnaires), and the one shown. */
  choices: { id: number; label: string }[]
  choice: number | null
}
type Show = 'number' | 'percent' | 'locations'
type Shape = Feature<Geometry, { name: string }> & { id: string }

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const W = 975, H = 610
const API_TYPE: Record<string, string> = { election: 'elections', questionnaire: 'questionnaires', 'ballot-measure': 'ballot-measures' }
const type = computed(() => String(route.params.type))
const id = computed(() => Number(route.params.id))

// The results page's two checkboxes, carried in the address.
const within = ref(route.query.within !== '0')
const outside = ref(route.query.outside !== '0')

// Number | Percent | Locations, and the race or question shown: kept in the address.
const show = ref<Show>((['number', 'percent', 'locations'] as const).find(x => x === route.query.show) ?? 'number')
const choice = ref<number | null>(route.query.choice ? Number(route.query.choice) : null)
/** The place whose numbers are shown below the map (a state or county FIPS). */
const picked = ref<string | null>(null)

// (c): the map opened on the poll's own area because everyone included showed nothing.
const autoNarrowed = ref(false)
let autoTried = false
let skipWatch = false

const title = ref('')
const data = ref<RespondentMap | null>(null)
const error = ref<string | null>(null)
const loading = ref(true)

const path = geoPath()
const stateShapes = ref<Shape[]>([])
const countyShapes = ref<Shape[]>([])
const stateBorders = ref('')
const nationOutline = ref('')

/** The state zoomed into (its FIPS), or null for the whole country. */
const zoom = ref<string | null>(null)

async function loadMap() {
  const topo = (await import('us-atlas/counties-albers-10m.json')).default
  const fc = (o: string) => (feature(topo, topo.objects[o] as any) as any).features as Shape[]
  stateShapes.value = fc('states')
  countyShapes.value = fc('counties')
  stateBorders.value = path(mesh(topo, topo.objects.states as any, (a: any, b: any) => a !== b)) ?? ''
  // The coasts and the country's edge (Alaska and Hawaii included).
  nationOutline.value = path(mesh(topo, topo.objects.nation as any)) ?? ''
}

async function loadData() {
  loading.value = true
  error.value = null
  try {
    const params: Record<string, string> = {}
    if (!within.value) params.withinPurview = 'false'
    if (!outside.value) params.outsidePurview = 'false'
    if (choice.value != null) params[type.value === 'election' ? 'race' : 'question'] = String(choice.value)
    const url = `/api/polls/${API_TYPE[type.value]}/${id.value}/results/map`
    let got = (await axios.get<RespondentMap>(url, { params })).data
    // (c) Everyone included but nothing can be shown (a few people elsewhere
    // would be given away by subtraction): open on the poll's own area
    // instead, if that shows something, and say so (2026-12-05). Once only,
    // so unticking and re-ticking the box shows the empty map as asked.
    if (!autoTried && within.value && outside.value && got.states.length === 0 && got.notShown > 0) {
      autoTried = true
      const narrowed = (await axios.get<RespondentMap>(url, { params: { ...params, outsidePurview: 'false' } })).data
      if (narrowed.states.length > 0) {
        autoNarrowed.value = true
        skipWatch = true
        outside.value = false
        got = narrowed
      }
    }
    autoTried = true
    data.value = got
    // Within the poll's area only: open on it (one state, or the states it spans).
    if (zoom.value == null) zoom.value = !outside.value && data.value.focusStates.length === 1 ? data.value.focusStates[0] : null
    choice.value = data.value.choice
  } catch (e: any) {
    error.value = e?.response?.data?.message ?? t('respondentMap.loadFailed')
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  if (!API_TYPE[type.value]) { error.value = t('respondentMap.loadFailed'); loading.value = false; return }
  axios.get<{ title: string }>(`/api/polls/${API_TYPE[type.value]}/${id.value}/results`)
    .then(r => { title.value = r.data.title }).catch(() => { /* the map still shows */ })
  await Promise.all([loadMap(), loadData()])
})
function syncQuery() {
  router.replace({ query: {
    ...route.query, within: within.value ? '1' : '0', outside: outside.value ? '1' : '0', show: show.value,
    ...(choice.value != null ? { choice: String(choice.value) } : {}),
  } })
}
watch([within, outside], () => {
  syncQuery()
  if (skipWatch) { skipWatch = false; return }
  autoNarrowed.value = false
  zoom.value = null
  loadData()
})
/** (a): narrow to the poll's own area from the empty-map message. */
function onlyWithin() { within.value = true; outside.value = false }
watch(show, syncQuery)
function pickChoice(v: number) { choice.value = v; syncQuery(); loadData() }

const byState = computed(() => new Map((data.value?.states ?? []).map(s => [s.fips, s])))
const shapeOf = (list: Shape[], fips: string) => list.find(s => s.id === fips)

// The view: the whole country, or the zoomed state's box with a margin.
const view = computed(() => {
  const s = zoom.value ? shapeOf(stateShapes.value, zoom.value) : null
  if (!s) return { x: 0, y: 0, w: W, h: H }
  const [[x0, y0], [x1, y1]] = path.bounds(s)
  const pad = Math.max(x1 - x0, y1 - y0) * 0.08
  let w = x1 - x0 + 2 * pad, h = y1 - y0 + 2 * pad
  // Keep the page's shape, so the map isn't stretched.
  if (w / h > W / H) h = w * H / W; else w = h * W / H
  return { x: (x0 + x1) / 2 - w / 2, y: (y0 + y1) / 2 - h / 2, w, h }
})
const scale = computed(() => view.value.w / W)   // SVG units per screen unit, at this zoom

interface Bubble { key: string; x: number; y: number; r: number; count: number; label: string; fips: string; votes: number[] }
const MAX_R = 34
function bubbles(items: { fips: string; count: number; label: string; votes: number[] }[], shapes: Shape[]): Bubble[] {
  const max = Math.max(1, ...items.map(i => i.count))
  return items.flatMap(i => {
    const s = shapeOf(shapes, i.fips)
    if (!s) return []
    const [x, y] = path.centroid(s)
    // Area proportional to the count: the radius grows with its square root.
    const r = Math.max(4, MAX_R * Math.sqrt(i.count / max)) * scale.value
    return [{ key: i.fips, x, y, r, count: i.count, label: i.label, fips: i.fips, votes: i.votes ?? [] }]
  }).sort((a, b) => b.r - a.r)   // small ones on top, so they stay clickable
}
const stateBubbles = computed(() => zoom.value ? [] : bubbles(
  (data.value?.states ?? []).map(s => ({ fips: s.fips, count: s.count, label: s.name, votes: s.votes })), stateShapes.value))
const zoomed = computed(() => (zoom.value ? byState.value.get(zoom.value) ?? null : null))
const countyBubbles = computed(() => zoomed.value ? bubbles(
  zoomed.value.counties.map(c => ({ fips: c.fips, count: c.count, label: c.name, votes: c.votes })), countyShapes.value) : [])
const zoomedCountyLines = computed(() => {
  if (!zoom.value) return ''
  return countyShapes.value.filter(c => c.id.startsWith(zoom.value!)).map(c => path(c) ?? '').join('')
})
/** In the zoomed state: respondents counted in the state but in no county bubble. */
const zoomedRest = computed(() => zoomed.value ? zoomed.value.count - zoomed.value.counties.reduce((n, c) => n + c.count, 0) : 0)
const zoomedName = computed(() => zoom.value ? (shapeOf(stateShapes.value, zoom.value)?.properties.name ?? '') : '')

// (b) Any state zooms in, with respondents shown or not (2026-12-05).
function clickState(fips: string) {
  if (!zoom.value) { zoom.value = fips; picked.value = byState.value.has(fips) ? fips : null }
}
function clickBubble(b: Bubble) {
  if (zoom.value) picked.value = b.fips
  else clickState(b.fips)
}
watch(zoom, z => { if (!z) picked.value = null })

// ---- How each place voted ----
const options = computed(() => data.value?.options ?? [])
/** An option as people read it: Yes/No translated; a party as given. */
function optionLabel(o: string): string {
  return o === 'yes' ? t('common.yes') : o === 'no' ? t('common.no') : o
}
/** Short, for a bubble's label: "Democratic" → "Dem.". */
function shortLabel(o: string): string {
  const l = optionLabel(o)
  return l.length <= 6 ? l : `${l.slice(0, 3)}.`
}
const PALETTE = ['#3b82f6', '#ef4444', '#22c55e', '#a855f7', '#eab308', '#14b8a6', '#f472b6', '#94a3b8']
function optionColor(o: string, i: number): string {
  const l = o.toLowerCase()
  if (l === 'yes') return '#22c55e'
  if (l === 'no') return '#ef4444'
  if (l.startsWith('democrat')) return '#3b82f6'
  if (l.startsWith('republican')) return '#ef4444'
  return PALETTE[(i + 2) % PALETTE.length]
}
const pct = (n: number, total: number) => (total > 0 ? Math.round((n / total) * 100) : 0)
/** The bubble's color: the leading option's (grey when tied or no votes); orange for Locations. */
function bubbleColor(votes: number[]): string {
  if (show.value === 'locations' || !votes.length) return '#ff8c00'
  const max = Math.max(...votes)
  if (max === 0 || votes.filter(v => v === max).length > 1) return '#94a3b8'
  const i = votes.indexOf(max)
  return optionColor(options.value[i], i)
}
/** A bubble's label lines in Number or Percent mode: options with votes, most first. */
function voteLines(votes: number[]): string[] {
  const total = votes.reduce((a, b) => a + b, 0)
  return votes.map((n, i) => ({ n, i })).filter(x => x.n > 0).sort((a, b) => b.n - a.n).slice(0, 3)
    .map(x => `${shortLabel(options.value[x.i])} ${show.value === 'percent' ? `${pct(x.n, total)}%` : x.n}`)
}
/** The picked place, for the panel below the map. */
const pickedPlace = computed(() => {
  if (!picked.value || !data.value) return null
  const st = byState.value.get(picked.value.slice(0, 2))
  if (!st) return null
  if (picked.value.length === 2) return { name: st.name, count: st.count, votes: st.votes ?? [] }
  const c = st.counties.find(x => x.fips === picked.value)
  return c ? { name: `${c.name}, ${st.initial}`, count: c.count, votes: c.votes ?? [] } : null
})
const pickedTotal = computed(() => (pickedPlace.value?.votes ?? []).reduce((a, b) => a + b, 0))
const choiceLabel = computed(() => type.value === 'election' ? t('respondentMap.race') : t('respondentMap.question'))
const resultsLink = computed(() => `/polls/${type.value}/${id.value}/results`)
</script>

<template>
  <div class="mx-auto max-w-5xl py-8">
    <h1 class="mb-1 text-2xl font-semibold text-slate-800">{{ $t('respondentMap.title') }}</h1>
    <p v-if="title" class="m-0 mb-1 text-sm text-slate-700" data-test="map-poll-title">{{ title }}</p>
    <p class="m-0 mb-3 text-sm">
      <router-link :to="resultsLink" class="underline">{{ $t('respondentMap.backToResults') }}</router-link>
    </p>
    <p class="m-0 mb-3 text-sm text-slate-600">{{ $t('respondentMap.intro') }}</p>

    <div class="mb-3 flex flex-wrap gap-x-4 gap-y-1 text-sm text-slate-700">
      <label class="flex items-center gap-2"><input v-model="within" type="checkbox" class="h-4 w-4" data-test="map-within" />{{ $t('results.withinPurview') }}</label>
      <label class="flex items-center gap-2"><input v-model="outside" type="checkbox" class="h-4 w-4" data-test="map-outside" />{{ $t('results.outsidePurview') }}</label>
    </div>

    <p v-if="error" class="text-sm text-red-700" role="alert">{{ error }}</p>
    <p v-else-if="loading" class="text-sm text-slate-600">{{ $t('common.loading') }}</p>
    <p v-else-if="!within && !outside" class="text-sm text-slate-600">{{ $t('respondentMap.pickGroup') }}</p>
    <p v-else-if="data?.mode === 'HIDDEN'" class="text-sm text-slate-600" data-test="map-hidden">{{ $t('respondentMap.hidden') }}</p>
    <p v-else-if="data?.mode === 'SUPPRESSED'" class="text-sm text-slate-600" data-test="map-suppressed">{{ $t('respondentMap.suppressed', { n: data.groupMinimum }) }}</p>

    <!-- (c) Opened on the poll's own area instead of everyone. -->
    <p v-if="autoNarrowed" class="m-0 mb-3 rounded-md border border-sky-300 bg-sky-50 p-3 text-sm text-sky-900" data-test="map-auto-narrowed">
      {{ $t('respondentMap.autoNarrowed', { min: data?.groupMinimum ?? 4 }) }}
    </p>

    <template v-if="data && stateShapes.length && (data.mode === 'STEPPED' || data.mode === 'LIVE') && (within || outside)">
      <label v-if="data.choices?.length" class="mb-3 flex max-w-xl flex-col gap-1 text-sm font-semibold text-slate-700">
        {{ choiceLabel }}
        <select :value="data.choice" data-test="map-choice"
          class="rounded border border-slate-300 p-2 text-sm font-normal text-slate-900 focus:border-slate-500 focus:outline-none"
          @change="pickChoice(Number(($event.target as HTMLSelectElement).value))">
          <option v-for="c in data.choices" :key="c.id" :value="c.id">{{ c.label }}</option>
        </select>
      </label>
      <div class="mb-2 flex flex-wrap items-center gap-3 text-sm">
        <span class="font-semibold text-slate-800" data-test="map-place">{{ zoom ? zoomedName : $t('respondentMap.wholeCountry') }}</span>
        <button v-if="zoom" type="button" class="rounded border border-slate-300 px-2 py-1 hover:bg-slate-50" data-test="map-back" @click="zoom = null">
          {{ $t('respondentMap.backToCountry') }}
        </button>
        <span v-else class="text-xs text-slate-500">{{ $t('respondentMap.clickState') }}</span>
      </div>

      <div class="relative">
      <!-- Number | Percent | Locations, centered in the map's top margin. -->
      <div role="radiogroup" :aria-label="$t('respondentMap.showLabel')" data-test="map-show"
        class="absolute left-1/2 top-2 z-10 flex -translate-x-1/2 gap-1 rounded-full bg-slate-900/80 p-1 text-xs text-white shadow">
        <label v-for="m in (['number', 'percent', 'locations'] as const)" :key="m"
          class="flex cursor-pointer items-center gap-1 rounded-full px-3 py-1"
          :class="show === m ? 'bg-white font-semibold text-slate-900' : 'hover:bg-white/10'">
          <input v-model="show" type="radio" name="map-show" :value="m" class="sr-only" :data-test="`map-show-${m}`" />
          {{ $t(`respondentMap.show_${m}`) }}
        </label>
      </div>
      <svg
        :viewBox="`${view.x} ${view.y} ${view.w} ${view.h}`"
        class="block w-full rounded-md"
        style="background: #0b2a5b; max-height: 78vh"
        role="img"
        :aria-label="$t('respondentMap.title')"
        data-test="respondent-map"
      >
        <path
          v-for="s in stateShapes"
          :key="s.id"
          :d="path(s) ?? ''"
          :fill="byState.has(s.id) ? (zoom === s.id ? 'rgba(255,255,255,0.06)' : 'rgba(255,140,0,0.22)') : 'transparent'"
          :class="!zoom ? 'cursor-pointer' : ''"
          :data-test="byState.has(s.id) ? `state-${s.id}` : undefined"
          :data-state="s.id"
          @click="clickState(s.id)"
        ><title v-if="byState.has(s.id)">{{ s.properties.name }}: {{ byState.get(s.id)!.count }}</title></path>
        <path v-if="zoom" :d="zoomedCountyLines" fill="none" stroke="#fff" stroke-opacity="0.35" :stroke-width="0.6 * scale" pointer-events="none" />
        <path :d="stateBorders" fill="none" stroke="#fff" stroke-opacity="0.7" :stroke-width="1 * scale" stroke-linejoin="round" pointer-events="none" />
        <path :d="nationOutline" fill="none" stroke="#fff" :stroke-width="1.6 * scale" stroke-linejoin="round" pointer-events="none" />
        <g v-for="b in (zoom ? countyBubbles : stateBubbles)" :key="b.key" :data-test="`bubble-${b.fips}`" class="cursor-pointer" @click="clickBubble(b)">
          <circle :cx="b.x" :cy="b.y" :r="b.r" :fill="bubbleColor(b.votes)" fill-opacity="0.8"
            :stroke="picked === b.fips ? '#facc15' : '#fff'" :stroke-width="(picked === b.fips ? 3 : 1.2) * scale" />
          <text
            v-if="show === 'locations' && b.r / scale >= 11"
            :x="b.x" :y="b.y" dy="0.35em" text-anchor="middle" fill="#fff" font-weight="700"
            :font-size="Math.min(16, b.r / scale * 0.8) * scale" pointer-events="none"
          >{{ b.count }}</text>
          <!-- Number / Percent: the place's votes, beside the bubble (zoomed in, or big enough). -->
          <text
            v-else-if="show !== 'locations' && (zoom || b.r / scale >= 14)"
            :x="b.x" :y="b.y - (voteLines(b.votes).length - 1) * 6.5 * scale" text-anchor="middle" fill="#fff" font-weight="700"
            :font-size="11 * scale" pointer-events="none" paint-order="stroke" stroke="#0b2a5b" :stroke-width="3 * scale"
            :data-test="`bubble-label-${b.fips}`"
          ><tspan v-for="(line, i) in voteLines(b.votes)" :key="i" :x="b.x" :dy="i === 0 ? '0.35em' : `${13 * scale}`">{{ line }}</tspan></text>
          <title>{{ b.label }}: {{ b.count }}</title>
        </g>
      </svg>
      </div>

      <!-- The legend: which color is which option. -->
      <ul v-if="show !== 'locations' && options.length" class="m-0 mt-2 flex list-none flex-wrap gap-x-4 gap-y-1 p-0 text-xs text-slate-700" data-test="map-legend">
        <li v-for="(o, i) in options" :key="o" class="flex items-center gap-1">
          <span class="inline-block h-3 w-3 rounded-full" :style="{ background: optionColor(o, i) }"></span>{{ optionLabel(o) }}
        </li>
        <li class="flex items-center gap-1"><span class="inline-block h-3 w-3 rounded-full" style="background: #94a3b8"></span>{{ $t('respondentMap.tied') }}</li>
      </ul>

      <!-- A clicked place: how many voted there, and how (number and percent). -->
      <div v-if="pickedPlace" class="mt-3 rounded-md border border-slate-200 p-3 text-sm" data-test="map-picked">
        <div class="mb-1 flex items-center justify-between gap-2">
          <strong class="text-slate-800">{{ pickedPlace.name }}</strong>
          <button type="button" class="text-xs underline" @click="picked = null">{{ $t('common.close') }}</button>
        </div>
        <p class="m-0 mb-1 text-slate-700">{{ $t('respondentMap.placeVoters', { n: pickedPlace.count }, pickedPlace.count) }}</p>
        <p v-if="pickedTotal === 0" class="m-0 text-slate-500">{{ $t('respondentMap.noVotesHere') }}</p>
        <ul v-else class="m-0 list-none p-0">
          <li v-for="(o, i) in options" :key="o" class="flex items-center gap-2">
            <span class="inline-block h-3 w-3 rounded-full" :style="{ background: optionColor(o, i) }"></span>
            <span class="min-w-24">{{ optionLabel(o) }}</span>
            <span class="font-semibold">{{ pickedPlace.votes[i] ?? 0 }}</span>
            <span class="text-slate-500">({{ pct(pickedPlace.votes[i] ?? 0, pickedTotal) }}%)</span>
          </li>
        </ul>
      </div>

      <!-- (a) Nothing to show: say why, and offer the poll's own area. -->
      <div v-if="data.states.length === 0 && data.notShown > 0" class="mt-2 rounded-md border border-orange-300 bg-orange-50 p-3 text-sm text-orange-900" data-test="map-empty">
        <p class="m-0">{{ $t('respondentMap.emptyWhy', { n: data.notShown, min: data.groupMinimum }, data.notShown) }}</p>
        <button v-if="outside" type="button" class="mt-2 rounded border border-orange-400 bg-white px-3 py-1 text-sm hover:bg-orange-100" data-test="map-only-within" @click="onlyWithin">
          {{ $t('respondentMap.onlyWithin') }}
        </button>
      </div>
      <p v-else-if="zoom && !zoomed" class="m-0 mt-2 text-sm text-slate-600" data-test="map-zoomed-empty">
        {{ $t('respondentMap.zoomedEmpty', { state: zoomedName, min: data.groupMinimum }) }}
      </p>
      <p class="m-0 mt-2 text-sm text-slate-700" data-test="map-total">{{ $t('respondentMap.total', { n: data.respondents }) }}</p>
      <p v-if="zoom && zoomedRest > 0" class="m-0 mt-1 text-xs text-slate-500" data-test="map-zoomed-rest">
        {{ $t('respondentMap.zoomedRest', { n: zoomedRest, state: zoomedName, min: data.groupMinimum }) }}
      </p>
      <p v-if="data.notShown > 0" class="m-0 mt-1 text-xs text-slate-500" data-test="map-not-shown">
        {{ $t('respondentMap.notShown', { n: data.notShown }) }}
      </p>
      <p class="m-0 mt-1 text-xs text-slate-500">
        {{ data.mode === 'LIVE' ? $t('respondentMap.liveNote') : $t('respondentMap.privacyNote', { n: data.groupMinimum }) }}
      </p>
    </template>
  </div>
</template>
