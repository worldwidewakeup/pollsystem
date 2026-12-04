<script setup lang="ts">
// Where a poll's respondents live (decided 2026-12-04): a US map with a bubble
// per state, and per county once zoomed into a state; the bigger the bubble,
// the more respondents (area grows with the count). Counts only, never how
// anyone answered. The numbers come from /api/polls/{type}/{id}/results/map,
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

interface MapCounty { fips: string; name: string; count: number }
interface MapState { fips: string; initial: string; name: string; count: number; counties: MapCounty[] }
interface RespondentMap {
  mode: 'HIDDEN' | 'SUPPRESSED' | 'STEPPED' | 'LIVE'
  groupMinimum: number
  respondents: number
  notShown: number
  states: MapState[]
  focusStates: string[]
}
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
    data.value = (await axios.get<RespondentMap>(`/api/polls/${API_TYPE[type.value]}/${id.value}/results/map`, { params })).data
    // Within the poll's area only: open on it (one state, or the states it spans).
    zoom.value = !outside.value && data.value.focusStates.length === 1 ? data.value.focusStates[0] : null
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
watch([within, outside], () => {
  router.replace({ query: { ...route.query, within: within.value ? '1' : '0', outside: outside.value ? '1' : '0' } })
  loadData()
})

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

interface Bubble { key: string; x: number; y: number; r: number; count: number; label: string; fips: string }
const MAX_R = 34
function bubbles(items: { fips: string; count: number; label: string }[], shapes: Shape[]): Bubble[] {
  const max = Math.max(1, ...items.map(i => i.count))
  return items.flatMap(i => {
    const s = shapeOf(shapes, i.fips)
    if (!s) return []
    const [x, y] = path.centroid(s)
    // Area proportional to the count: the radius grows with its square root.
    const r = Math.max(4, MAX_R * Math.sqrt(i.count / max)) * scale.value
    return [{ key: i.fips, x, y, r, count: i.count, label: i.label, fips: i.fips }]
  }).sort((a, b) => b.r - a.r)   // small ones on top, so they stay clickable
}
const stateBubbles = computed(() => zoom.value ? [] : bubbles(
  (data.value?.states ?? []).map(s => ({ fips: s.fips, count: s.count, label: s.name })), stateShapes.value))
const zoomed = computed(() => (zoom.value ? byState.value.get(zoom.value) ?? null : null))
const countyBubbles = computed(() => zoomed.value ? bubbles(
  zoomed.value.counties.map(c => ({ fips: c.fips, count: c.count, label: c.name })), countyShapes.value) : [])
const zoomedCountyLines = computed(() => {
  if (!zoom.value) return ''
  return countyShapes.value.filter(c => c.id.startsWith(zoom.value!)).map(c => path(c) ?? '').join('')
})
/** In the zoomed state: respondents counted in the state but in no county bubble. */
const zoomedRest = computed(() => zoomed.value ? zoomed.value.count - zoomed.value.counties.reduce((n, c) => n + c.count, 0) : 0)
const zoomedName = computed(() => zoom.value ? (shapeOf(stateShapes.value, zoom.value)?.properties.name ?? '') : '')

function clickState(fips: string) {
  if (!zoom.value && byState.value.has(fips)) zoom.value = fips
}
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

    <template v-if="data && stateShapes.length && (data.mode === 'STEPPED' || data.mode === 'LIVE') && (within || outside)">
      <div class="mb-2 flex flex-wrap items-center gap-3 text-sm">
        <span class="font-semibold text-slate-800" data-test="map-place">{{ zoom ? zoomedName : $t('respondentMap.wholeCountry') }}</span>
        <button v-if="zoom" type="button" class="rounded border border-slate-300 px-2 py-1 hover:bg-slate-50" data-test="map-back" @click="zoom = null">
          {{ $t('respondentMap.backToCountry') }}
        </button>
        <span v-else class="text-xs text-slate-500">{{ $t('respondentMap.clickState') }}</span>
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
          :class="!zoom && byState.has(s.id) ? 'cursor-pointer' : ''"
          :data-test="byState.has(s.id) ? `state-${s.id}` : undefined"
          @click="clickState(s.id)"
        ><title v-if="byState.has(s.id)">{{ s.properties.name }}: {{ byState.get(s.id)!.count }}</title></path>
        <path v-if="zoom" :d="zoomedCountyLines" fill="none" stroke="#fff" stroke-opacity="0.35" :stroke-width="0.6 * scale" pointer-events="none" />
        <path :d="stateBorders" fill="none" stroke="#fff" stroke-opacity="0.7" :stroke-width="1 * scale" stroke-linejoin="round" pointer-events="none" />
        <path :d="nationOutline" fill="none" stroke="#fff" :stroke-width="1.6 * scale" stroke-linejoin="round" pointer-events="none" />
        <g v-for="b in (zoom ? countyBubbles : stateBubbles)" :key="b.key" :data-test="`bubble-${b.fips}`" :class="zoom ? '' : 'cursor-pointer'" @click="clickState(b.fips)">
          <circle :cx="b.x" :cy="b.y" :r="b.r" fill="#ff8c00" fill-opacity="0.75" stroke="#fff" :stroke-width="1.2 * scale" />
          <text
            v-if="b.r / scale >= 11"
            :x="b.x" :y="b.y" dy="0.35em" text-anchor="middle" fill="#fff" font-weight="700"
            :font-size="Math.min(16, b.r / scale * 0.8) * scale" pointer-events="none"
          >{{ b.count }}</text>
          <title>{{ b.label }}: {{ b.count }}</title>
        </g>
      </svg>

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
