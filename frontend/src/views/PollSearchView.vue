<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import axios from 'axios'
import { useI18n } from 'vue-i18n'
import { useAuthStore } from '@/stores/auth'
import { useGeoPicker } from '@/composables/useGeoPicker'
import ScrollEnds from '@/components/ScrollEnds.vue'

const { t } = useI18n()
const auth = useAuthStore()

interface ZipState {
  code: string
  state: string
}
interface PollSearchResult {
  id: number
  type: 'Questionnaire' | 'Election' | 'BallotMeasure'
  title: string
  closeDate: string | null
  zipcodes: ZipState[]
  regionLabel: string | null
  /** Admins and supers only (the server sends null to everyone else). */
  creatorEmail?: string | null
  /** Ballot measures: the election they're on (and voted with). */
  electionId?: number | null
  electionTitle?: string | null
  /** A referendum: no election, its own area. */
  referendum?: boolean
  /** How many people have responded. */
  respondents?: number
}
interface SearchSuggestions {
  titles: string[]
  candidates: string[]
}
// State and county row types come from the useGeoPicker composable
// directly now — the only one this view still constructs by hand is
// CountyZipRow, used by loadZipcodesByState's POST response binding.
interface CountyZipRow { id: number; countyId: number; zipcode: string }

// Which row's "extra zipcodes" popover is open. null = closed.
const expandedKey = ref<string | null>(null)
function rowKey(r: PollSearchResult): string {
  return `${r.type}-${r.id}`
}
function toggleExpand(r: PollSearchResult, e: MouseEvent) {
  e.stopPropagation()
  expandedKey.value = expandedKey.value === rowKey(r) ? null : rowKey(r)
}
function closeExpanded() {
  expandedKey.value = null
}
function onDocClick(e: MouseEvent) {
  // Close if the click was outside any open popover or its trigger.
  const target = e.target as HTMLElement | null
  if (!target?.closest('[data-zip-popover]') && !target?.closest('[data-zip-trigger]')) {
    expandedKey.value = null
  }
  if (!target?.closest('[data-zip-picker]')) {
    zipPickerOpen.value = false
  }
  if (!target?.closest('[data-state-picker]')) {
    statePickerOpen.value = false
  }
  if (!target?.closest('[data-county-picker]')) {
    countyPickerOpen.value = false
  }
}
function onEsc(e: KeyboardEvent) {
  if (e.key === 'Escape') {
    expandedKey.value = null
    zipPickerOpen.value = false
    statePickerOpen.value = false
    countyPickerOpen.value = false
  }
}
// Distinct values drawn from active polls, shown as native <datalist> hints.
const suggestions = ref<SearchSuggestions>({ titles: [], candidates: [] })

async function loadSuggestions() {
  try {
    const res = await axios.get<SearchSuggestions>('/api/polls/search/suggestions')
    suggestions.value = res.data
  } catch {
    // Autocomplete is a convenience; a failure here shouldn't block searching.
  }
}

// Geography cascade. Shared logic (loadStates, loadCounties, loadZips,
// per-section displayed/selected/filter refs, Select-all + indeterminate,
// keystroke shortcuts, tooMany render-cap) lives in useGeoPicker. This
// view's wiring keeps the popup-dropdown UX (open/closed state, summary
// labels, shift-click ranges) and the PollSearch-specific quirk of
// auto-loading zips by state when no county is picked yet.
//
// enablePrefixSearch: true → typing in the County/Zip filter without a
// state context does a debounced prefix lookup against /api/counties or
// /api/zipcodes, populating items in-place.
const { states, counties, zips } = useGeoPicker({ enablePrefixSearch: true })

const lastClickedStateIndex = ref<number | null>(null)
const lastClickedCountyIndex = ref<number | null>(null)
const lastClickedZipIndex = ref<number | null>(null)

async function loadZipcodesByState(stateIds: number[]) {
  try {
    const res = await axios.post<CountyZipRow[]>('/api/zipcodes', { stateIds })
    zips.items.value = res.data
  } catch {
    zips.items.value = []
  }
}

// "Auto-load zips by state when no county is picked" — useGeoPicker only
// fetches zips when COUNTIES change. PollSearch wants the zip dropdown
// populated immediately on state selection so the user can filter zip
// codes without first picking a county. Derived key avoids double-firing
// when a state change cascades into a county reset in the same tick.
const stateZipQueryKey = computed(() => {
  if (counties.selected.value.length > 0) return '' // county-mode: composable handles
  if (states.selected.value.length === 0) return '' // empty-mode: composable handles
  return states.selected.value.slice().sort((a, b) => a - b).join(',')
})
watch(stateZipQueryKey, async (key, prev) => {
  if (key === '') {
    // Falling out of state-mode (cleared, or counties just got picked).
    // Composable's loadZips handles county-mode; on full clear, force [].
    if (prev !== '' && states.selected.value.length === 0) {
      zips.items.value = []
    }
    return
  }
  if (key !== prev) await loadZipcodesByState(states.selected.value)
})

// PollSearchView clears the zip selection on any state/county change
// (filter-bar UX, not authoring). Also resets shift-click anchors so
// the next click starts a fresh range.
watch(states.selected, () => {
  zips.selected.value = []
  lastClickedCountyIndex.value = null
  lastClickedZipIndex.value = null
}, { deep: true })
watch(counties.selected, () => {
  zips.selected.value = []
  lastClickedZipIndex.value = null
}, { deep: true })

onMounted(() => {
  document.addEventListener('click', onDocClick)
  document.addEventListener('keydown', onEsc)
  loadSuggestions()
})
onBeforeUnmount(() => {
  document.removeEventListener('click', onDocClick)
  document.removeEventListener('keydown', onEsc)
})

const filters = reactive({
  title: '',
  candidateName: '',
  type: '',
  excludeNationwide: false,
  includeClosed: false
})

// Candidates only exist on Elections, so the candidate-name field is
// only relevant when the type filter is empty (Any) or 'Election'.
const candidateFilterApplicable = computed(
  () => filters.type === '' || filters.type === 'Election'
)
// Clear a stale candidateName the moment the user switches the type
// filter to something candidate-less, so it doesn't get tacked onto
// the next search request.
watch(() => filters.type, () => {
  if (!candidateFilterApplicable.value) filters.candidateName = ''
})

// Picker open state (popup-dropdown UX). Outside-click and Escape are
// handled at the document level (onDocClick, onEsc above).
const statePickerOpen = ref(false)
const countyPickerOpen = ref(false)
const zipPickerOpen = ref(false)

const statePickerSummary = computed<string>(() => {
  if (states.selected.value.length === 0) return t('search.filters.stateAny')
  if (states.selected.value.length === 1) {
    return states.items.value.find(s => s.id === states.selected.value[0])?.name
      ?? t('search.filters.stateAny')
  }
  return t('search.filters.stateNSelected', { n: states.selected.value.length })
})
const countyPickerSummary = computed<string>(() => {
  if (counties.selected.value.length === 0) return t('search.filters.countyAny')
  if (counties.selected.value.length === 1) {
    return counties.items.value.find(c => c.id === counties.selected.value[0])?.name
      ?? t('search.filters.countyAny')
  }
  return t('search.filters.countyNSelected', { n: counties.selected.value.length })
})
const zipPickerSummary = computed<string>(() => {
  if (zips.selected.value.length === 1) return zips.selected.value[0]
  if (zips.selected.value.length > 1) {
    return t('search.filters.zipcodeNSelected', { n: zips.selected.value.length })
  }
  return t('search.filters.zipcodeAny')
})

// Shift-click range handlers — PollSearch-specific UX the composable
// doesn't cover. Each picker tracks the last single-click index so a
// subsequent shift-click adds the contiguous slice between them.
function onStateClick(e: MouseEvent, idx: number, id: number) {
  const target = e.target as HTMLInputElement
  const willBeChecked = target.checked
  if (e.shiftKey && lastClickedStateIndex.value !== null) {
    const a = lastClickedStateIndex.value
    const b = idx
    const [start, end] = a < b ? [a, b] : [b, a]
    const rangeIds = states.displayed.value.slice(start, end + 1).map(s => s.id)
    if (willBeChecked) {
      states.selected.value = Array.from(new Set([...states.selected.value, ...rangeIds]))
    } else {
      const remove = new Set(rangeIds)
      states.selected.value = states.selected.value.filter(x => !remove.has(x))
    }
  } else {
    if (willBeChecked) {
      if (!states.selected.value.includes(id)) {
        states.selected.value = [...states.selected.value, id]
      }
    } else {
      states.selected.value = states.selected.value.filter(x => x !== id)
    }
  }
  lastClickedStateIndex.value = idx
}
function onCountyClick(e: MouseEvent, idx: number, id: number) {
  const target = e.target as HTMLInputElement
  const willBeChecked = target.checked
  if (e.shiftKey && lastClickedCountyIndex.value !== null) {
    const a = lastClickedCountyIndex.value
    const b = idx
    const [start, end] = a < b ? [a, b] : [b, a]
    const rangeIds = counties.displayed.value.slice(start, end + 1).map(c => c.id)
    if (willBeChecked) {
      counties.selected.value = Array.from(new Set([...counties.selected.value, ...rangeIds]))
    } else {
      const remove = new Set(rangeIds)
      counties.selected.value = counties.selected.value.filter(x => !remove.has(x))
    }
  } else {
    if (willBeChecked) {
      if (!counties.selected.value.includes(id)) {
        counties.selected.value = [...counties.selected.value, id]
      }
    } else {
      counties.selected.value = counties.selected.value.filter(x => x !== id)
    }
  }
  lastClickedCountyIndex.value = idx
}
// Keystroke handlers — most behavior comes from the composable's
// onFilterKeydown (Enter/Esc/Ctrl-A/Ctrl-Shift-A/Shift-*/Shift-0). State
// also wants Enter/Esc to close its popup (no filter input in the State
// dropdown), so we override.
function onStateKeydown(e: KeyboardEvent) {
  if (e.key === 'Enter' || e.key === 'Escape') {
    e.preventDefault()
    e.stopPropagation()
    statePickerOpen.value = false
    return
  }
  // Reuse composable's select-all logic for the modifier shortcuts.
  states.onFilterKeydown(e)
  // Composable handler bumps lastClickedStateIndex out of sync — reset
  // so the next single-click starts a fresh range.
  if (e.defaultPrevented) lastClickedStateIndex.value = null
}
function onCountyKeydown(e: KeyboardEvent) {
  counties.onFilterKeydown(e)
  if (e.defaultPrevented && (e.ctrlKey || e.metaKey || e.shiftKey)) {
    lastClickedCountyIndex.value = null
  }
}
function onZipKeydown(e: KeyboardEvent) {
  zips.onFilterKeydown(e)
  if (e.defaultPrevented && (e.ctrlKey || e.metaKey || e.shiftKey)) {
    lastClickedZipIndex.value = null
  }
}
function onZipClick(e: MouseEvent, idx: number, code: string) {
  const target = e.target as HTMLInputElement
  const willBeChecked = target.checked
  if (e.shiftKey && lastClickedZipIndex.value !== null) {
    const a = lastClickedZipIndex.value
    const b = idx
    const [start, end] = a < b ? [a, b] : [b, a]
    const rangeCodes = zips.displayed.value.slice(start, end + 1).map(z => z.zipcode)
    if (willBeChecked) {
      zips.selected.value = Array.from(new Set([...zips.selected.value, ...rangeCodes]))
    } else {
      const remove = new Set(rangeCodes)
      zips.selected.value = zips.selected.value.filter(z => !remove.has(z))
    }
  } else {
    if (willBeChecked) {
      if (!zips.selected.value.includes(code)) {
        zips.selected.value = [...zips.selected.value, code]
      }
    } else {
      zips.selected.value = zips.selected.value.filter(z => z !== code)
    }
  }
  lastClickedZipIndex.value = idx
}

function isClosed(r: PollSearchResult): boolean {
  return !!r.closeDate && new Date(r.closeDate).getTime() <= Date.now()
}

const results = ref<PollSearchResult[]>([])
const loading = ref(false)
const searched = ref(false)
const error = ref<string | null>(null)

// ---------- column sorting (client-side, on top of the backend's
// active-first ordering — picking a column overrides that order) ----------
type SortKey = 'title' | 'type' | 'zipcode' | 'creator' | 'election' | 'responses' | 'closeDate'
const sortKey = ref<SortKey | null>(null)
const sortDir = ref<'asc' | 'desc'>('asc')
function toggleSort(k: SortKey) {
  if (sortKey.value === k) sortDir.value = sortDir.value === 'asc' ? 'desc' : 'asc'
  else { sortKey.value = k; sortDir.value = 'asc' }
}
function sortValue(r: PollSearchResult, k: SortKey): string | number {
  switch (k) {
    case 'title': return r.title.toLowerCase()
    case 'type': return r.type
    // The zipcodes payload is already sorted by code from the backend,
    // so taking the first item gives a stable alphanumeric anchor.
    case 'zipcode': return r.zipcodes[0]?.code ?? ''
    case 'creator': return (r.creatorEmail ?? '').toLowerCase()
    case 'election': return (r.electionTitle ?? '').toLowerCase()
    case 'responses': return r.respondents ?? 0
    // ISO timestamps are lex-sortable. Null close-date = "never closes",
    // sorts after every real date in ascending order.
    case 'closeDate': return r.closeDate ?? '￿'
  }
}
// The Creator column: only when the server sent creator emails (admins and supers).
const showCreator = computed(() => results.value.some(r => r.creatorEmail))
// ---------- Columns: choose which to show (narrow phones) ----------
// Title and the View results / Vote links always show. Remembered on this
// device; the first time on a narrow screen, the wide columns start hidden.
type ColumnKey = 'type' | 'zipcodes' | 'creator' | 'election' | 'responses' | 'closes'
const COLUMNS_KEY = 'pollSearch.columns'
const ALL_SHOWN: Record<ColumnKey, boolean> = { type: true, zipcodes: true, creator: true, election: true, responses: true, closes: true }
function initialColumns(): Record<ColumnKey, boolean> {
  try {
    const saved = JSON.parse(localStorage.getItem(COLUMNS_KEY) ?? 'null')
    if (saved && typeof saved === 'object') return { ...ALL_SHOWN, ...saved }
  } catch { /* storage unavailable: use the defaults */ }
  const narrow = typeof window !== 'undefined' && window.innerWidth < 640
  return narrow ? { ...ALL_SHOWN, zipcodes: false, creator: false, election: false } : { ...ALL_SHOWN }
}
const columns = reactive(initialColumns())
watch(columns, (v) => {
  try { localStorage.setItem(COLUMNS_KEY, JSON.stringify(v)) } catch { /* not remembered */ }
}, { deep: true })

// The For Election column: only when a ballot measure is among the results.
const showElection = computed(() => results.value.some(r => r.electionTitle))
/** The first 15 characters of an election's title, then "..." (full title on hover). */
const shortTitle = (title: string) => title.length > 15 ? `${title.slice(0, 15)}...` : title
/** Where Vote goes: a ballot measure is voted on with its election, scrolled to the measure. */
function voteLink(r: PollSearchResult): string | { path: string; query: Record<string, string> } {
  if (r.type === 'BallotMeasure' && r.electionId) return { path: `/polls/election/${r.electionId}`, query: { measure: String(r.id) } }
  return `/polls/${routeMap(r.type)}/${r.id}`
}

/** The first 5 letters of the email, then "...". */
const shortEmail = (email: string) => email.length > 5 ? `${email.slice(0, 5)}...` : email

const sortedResults = computed<PollSearchResult[]>(() => {
  if (sortKey.value === null) return results.value
  const dir = sortDir.value === 'asc' ? 1 : -1
  const k = sortKey.value
  return results.value.slice().sort((a, b) => {
    const av = sortValue(a, k), bv = sortValue(b, k)
    if (av < bv) return -dir
    if (av > bv) return dir
    return 0
  })
})
function sortIndicator(k: SortKey): string {
  if (sortKey.value !== k) return ''
  return sortDir.value === 'asc' ? ' ▲' : ' ▼'
}

/** A referendum (2026-12-05) is a ballot measure with its own area, voted on by itself. */
function typeLabel(r: PollSearchResult): string {
  return r.referendum ? t('creator.dashboard.typeReferendum') : r.type
}

function routeMap(type: string): string {
  switch (type) {
    case 'Questionnaire': return 'questionnaire'
    case 'Election': return 'election'
    case 'BallotMeasure': return 'ballot-measure'
    default: return type.toLowerCase()
  }
}

async function search() {
  loading.value = true
  error.value = null
  try {
    const params: Record<string, string> = {}
    if (filters.title.trim()) params.title = filters.title.trim()
    // The narrowest place picked counts: zipcodes, else counties, else states.
    // A county works without a state too (picking "Whatcom" alone used to be
    // dropped, so the search returned every poll).
    const typedZip = zips.filter.value.trim()
    if (zips.selected.value.length > 0) {
      params.zipcode = zips.selected.value.join(',')
    } else if (states.selected.value.length === 0 && counties.selected.value.length === 0 && typedZip) {
      // Typeahead mode: no state or county picked; the typed text is the zipcode.
      params.zipcode = typedZip
    } else if (counties.selected.value.length > 0) {
      params.countyId = counties.selected.value.join(',')
    } else if (states.selected.value.length > 0) {
      params.stateId = states.selected.value.join(',')
    }
    if (filters.candidateName.trim()) params.candidateName = filters.candidateName.trim()
    if (filters.type) params.type = filters.type
    if (filters.excludeNationwide) params.excludeNationwide = 'true'
    if (filters.includeClosed) params.includeClosed = 'true'
    const res = await axios.get<PollSearchResult[]>('/api/polls/search', { params })
    results.value = res.data
    searched.value = true
    saveSearch()
  } catch (e: any) {
    error.value = e?.response?.data?.message ?? t('search.errorFailed')
  } finally {
    loading.value = false
  }
}

// ---------- Back keeps the search (2026-10-28) ----------
// Opening a poll (View results / Vote) and pressing Back used to show an empty
// search. The last search in this tab (filters, picks, results, sort, scroll)
// is kept in sessionStorage and put back when the page is reached with Back;
// then it's re-run quietly so counts are current. Arriving from a link (the
// Vote menu) still starts fresh.
const SAVED_KEY = 'pollSearch.last'
interface SavedSearch {
  filters: typeof filters
  stateIds: number[]
  countyIds: number[]
  zipcodes: string[]
  typedZip: string
  results: PollSearchResult[]
  sortKey: SortKey | null
  sortDir: 'asc' | 'desc'
  scrollY: number
}
function readSaved(): SavedSearch | null {
  try { return JSON.parse(sessionStorage.getItem(SAVED_KEY) ?? 'null') } catch { return null }
}
function saveSearch(scrollY = 0) {
  const saved: SavedSearch = {
    filters: { ...filters },
    stateIds: [...states.selected.value],
    countyIds: [...counties.selected.value],
    zipcodes: [...zips.selected.value],
    typedZip: zips.filter.value,
    results: results.value,
    sortKey: sortKey.value,
    sortDir: sortDir.value,
    scrollY,
  }
  try { sessionStorage.setItem(SAVED_KEY, JSON.stringify(saved)) } catch { /* full or blocked: Back starts fresh */ }
}
// Leaving the page: remember where the list was scrolled to.
onBeforeUnmount(() => {
  const saved = readSaved()
  if (saved && searched.value) saveSearch(window.scrollY)
})

/** Resolves once [done] is true (or after [ms], so a failed load can't hang the restore). */
function until(done: () => boolean, ms = 8000): Promise<void> {
  return new Promise(resolve => {
    if (done()) return resolve()
    const timer = setTimeout(() => { stop(); resolve() }, ms)
    const stop = watch(done, v => { if (v) { clearTimeout(timer); stop(); resolve() } })
  })
}

async function restoreSearch(saved: SavedSearch) {
  Object.assign(filters, saved.filters)
  sortKey.value = saved.sortKey
  sortDir.value = saved.sortDir
  results.value = saved.results
  searched.value = true
  await nextTick()
  requestAnimationFrame(() => window.scrollTo(0, saved.scrollY))
  // The pickers clear narrower picks when a wider one changes, so put them
  // back widest first, letting each one's list load before the next.
  if (saved.stateIds.length) {
    states.selected.value = saved.stateIds
    await nextTick()
    await until(() => !counties.loading.value)
  }
  if (saved.countyIds.length) {
    counties.selected.value = saved.countyIds
    await nextTick()
    await until(() => !zips.loading.value)
  }
  if (saved.zipcodes.length) zips.selected.value = saved.zipcodes
  if (saved.typedZip) zips.filter.value = saved.typedZip
  await nextTick()
  const y = window.scrollY
  await search()
  window.scrollTo(0, y)
}

onMounted(() => {
  const saved = readSaved()
  const cameBack = !!(window.history.state as { forward?: unknown } | null)?.forward
  if (saved && cameBack) restoreSearch(saved)
})
</script>

<template>
  <div data-component="poll-search-view" class="mx-auto max-w-5xl py-8">
    <h1 class="mb-2 text-2xl font-semibold text-slate-800">
      {{ auth.isAuthenticated ? $t('search.headingAuthed') : $t('search.headingGuest') }}
    </h1>
    <p v-if="!auth.isAuthenticated" class="mb-6 text-sm text-slate-600">
      {{ $t('search.guestIntroBefore') }}
      <router-link to="/login" class="text-slate-800 underline">{{ $t('search.guestIntroSignIn') }}</router-link>
      {{ $t('search.guestIntroAfter') }}
    </p>

    <form
      @submit.prevent="search"
      class="mb-6 grid grid-cols-1 items-end gap-3 rounded-md bg-slate-50 p-4 sm:grid-cols-[repeat(auto-fit,minmax(180px,1fr))]"
    >
      <label class="flex flex-col gap-1 text-xs font-semibold text-slate-700">
        {{ $t('search.filters.titleContains') }}
        <input
          v-model="filters.title"
          type="text"
          list="title-suggestions"
          autocomplete="off"
          class="rounded border border-slate-300 p-2 text-sm font-normal text-slate-900 focus:border-slate-500 focus:outline-none"
        />
        <datalist id="title-suggestions">
          <option v-for="s in suggestions.titles" :key="s" :value="s" />
        </datalist>
      </label>
      <label class="flex flex-col gap-1 text-xs font-semibold text-slate-700">
        <span :title="$t('search.filters.stateHelp')" class="cursor-help">
          {{ $t('search.filters.state') }}
        </span>
        <div data-state-picker class="relative">
          <button
            type="button"
            @click.stop="statePickerOpen = !statePickerOpen"
            :aria-expanded="statePickerOpen"
            class="flex w-full items-center justify-between rounded border border-slate-300 bg-white p-2 text-left text-sm font-normal text-slate-900 hover:bg-slate-50 focus:border-slate-500 focus:outline-none"
          >
            <span>{{ statePickerSummary }}</span>
            <svg
              xmlns="http://www.w3.org/2000/svg"
              viewBox="0 0 20 20"
              class="ml-2 h-4 w-4 text-slate-500 transition-transform"
              :class="{ 'rotate-180': statePickerOpen }"
              aria-hidden="true"
            ><path fill="currentColor" d="M5.3 7.3 4 8.6 10 14.6l6-6L14.7 7.3 10 12z" /></svg>
          </button>
          <div
            v-if="statePickerOpen"
            tabindex="0"
            @keydown="onStateKeydown"
            class="absolute left-0 right-0 z-20 mt-1 max-h-48 overflow-y-auto rounded border border-slate-300 bg-white p-1 text-sm font-normal text-slate-900 shadow-lg focus:outline-none focus:ring-1 focus:ring-slate-400"
          >
            <label
              v-if="states.displayed.value.length > 0"
              class="sticky top-0 flex items-center gap-2 rounded border-b border-slate-200 bg-slate-50 px-2 py-1 text-xs font-semibold text-slate-700"
            >
              <input
                :ref="el => states.selectAllRef.value = el as HTMLInputElement | null"
                type="checkbox"
                :checked="states.allSelected.value"
                @change="states.toggleAll"
                class="h-3.5 w-3.5"
              />
              <span>{{ $t('zipSetter.selectAll', { total: states.displayed.value.length }) }}</span>
            </label>
            <label
              v-for="(s, idx) in states.displayed.value"
              :key="s.id"
              class="flex items-center gap-2 rounded px-2 py-0.5 text-xs font-normal hover:bg-slate-50"
            >
              <input
                type="checkbox"
                :checked="states.selected.value.includes(s.id)"
                @click="onStateClick($event, idx, s.id)"
                class="h-3.5 w-3.5"
              />
              <span>{{ s.name }}</span>
            </label>
          </div>
        </div>
        <span
          v-if="statePickerOpen && states.displayed.value.length > 1"
          class="text-xs font-normal text-slate-500"
        >{{ $t('search.filters.zipcodeShiftHint') }}</span>
      </label>
      <label class="flex flex-col gap-1 text-xs font-semibold text-slate-700">
        <span :title="$t('search.filters.countyHelp')" class="cursor-help">
          {{ $t('search.filters.county') }}
        </span>
        <div data-county-picker class="relative">
          <button
            type="button"
            @click.stop="countyPickerOpen = !countyPickerOpen"
            :aria-expanded="countyPickerOpen"
            class="flex w-full items-center justify-between rounded border border-slate-300 bg-white p-2 text-left text-sm font-normal text-slate-900 hover:bg-slate-50 focus:border-slate-500 focus:outline-none"
          >
            <span>{{ countyPickerSummary }}</span>
            <svg
              xmlns="http://www.w3.org/2000/svg"
              viewBox="0 0 20 20"
              class="ml-2 h-4 w-4 text-slate-500 transition-transform"
              :class="{ 'rotate-180': countyPickerOpen }"
              aria-hidden="true"
            ><path fill="currentColor" d="M5.3 7.3 4 8.6 10 14.6l6-6L14.7 7.3 10 12z" /></svg>
          </button>
          <div
            v-if="countyPickerOpen"
            tabindex="0"
            @keydown="onCountyKeydown"
            class="absolute left-0 right-0 z-20 mt-1 rounded border border-slate-300 bg-white text-sm font-normal text-slate-900 shadow-lg focus:outline-none focus:ring-1 focus:ring-slate-400"
          >
            <input
              v-model="counties.filter.value"
              type="text"
              autocomplete="off"
              :placeholder="states.selected.value.length === 0 ? $t('search.filters.countyTypeahead') : $t('search.filters.countyFilter')"
              class="block w-full rounded-t border-b border-slate-300 p-2 text-xs font-normal text-slate-900 focus:border-slate-500 focus:outline-none"
            />
            <div class="max-h-48 overflow-y-auto p-1">
              <div
                v-if="counties.displayed.value.length === 0"
                class="px-2 py-1 text-xs text-slate-500"
              >{{ states.selected.value.length === 0 && counties.filter.value.trim() === '' ? $t('search.filters.countyStartHint') : $t('search.filters.countyNoMatches') }}</div>
              <label
                v-if="counties.displayed.value.length > 0"
                class="sticky top-0 z-10 flex items-center gap-2 border-b border-slate-200 bg-slate-50 px-2 py-1 text-xs font-semibold text-slate-700"
              >
                <input
                  :ref="el => counties.selectAllRef.value = el as HTMLInputElement | null"
                  type="checkbox"
                  :checked="counties.allSelected.value"
                  @change="counties.toggleAll"
                  class="h-3.5 w-3.5"
                />
                <span>{{ $t('zipSetter.selectAll', { total: counties.displayed.value.length }) }}</span>
              </label>
              <label
                v-for="(c, idx) in counties.displayed.value"
                :key="c.id"
                class="flex items-center gap-2 rounded px-2 py-0.5 text-xs font-normal hover:bg-slate-50"
              >
                <input
                  type="checkbox"
                  :checked="counties.selected.value.includes(c.id)"
                  @click="onCountyClick($event, idx, c.id)"
                  class="h-3.5 w-3.5"
                />
                <span>{{ c.name }}</span>
              </label>
            </div>
          </div>
        </div>
        <span
          v-if="countyPickerOpen && counties.displayed.value.length > 1"
          class="text-xs font-normal text-slate-500"
        >{{ $t('search.filters.zipcodeShiftHint') }}</span>
      </label>
      <label class="flex flex-col gap-1 text-xs font-semibold text-slate-700">
        <span :title="$t('search.filters.zipcodeHelp')" class="cursor-help">
          {{ $t('search.filters.zipcode') }}
        </span>

        <!-- Mode A: no state picked → typeahead input with native datalist
             of prefix matches. Single-zip search; multi-zip picking
             unlocks once any state is selected. -->
        <template v-if="states.selected.value.length === 0">
          <input
            v-model="zips.filter.value"
            type="text"
            inputmode="numeric"
            maxlength="5"
            autocomplete="off"
            list="zip-typeahead-options"
            :placeholder="$t('search.filters.zipcodeTypeahead')"
            class="rounded border border-slate-300 p-2 text-sm font-normal text-slate-900 focus:border-slate-500 focus:outline-none"
          />
          <datalist id="zip-typeahead-options">
            <option v-for="z in zips.displayed.value" :key="z.id" :value="z.zipcode" />
          </datalist>
        </template>

        <!-- Mode B: a state is selected → pre-populated dropdown of zips
             in that state (or in the picked county). Click to open;
             checkboxes for multi-select. -->
        <template v-else>
          <div
            v-if="zips.displayed.value.length === 0"
            class="rounded border border-slate-300 bg-slate-50 p-2 text-xs font-normal text-slate-500"
          >{{ $t('search.filters.zipcodeNone') }}</div>
          <div v-else data-zip-picker class="relative">
            <button
              type="button"
              @click.stop="zipPickerOpen = !zipPickerOpen"
              :aria-expanded="zipPickerOpen"
              class="flex w-full items-center justify-between rounded border border-slate-300 bg-white p-2 text-left text-sm font-normal text-slate-900 hover:bg-slate-50 focus:border-slate-500 focus:outline-none"
            >
              <span class="font-mono">{{ zipPickerSummary }}</span>
              <svg
                xmlns="http://www.w3.org/2000/svg"
                viewBox="0 0 20 20"
                class="ml-2 h-4 w-4 text-slate-500 transition-transform"
                :class="{ 'rotate-180': zipPickerOpen }"
                aria-hidden="true"
              >
                <path
                  fill="currentColor"
                  d="M5.3 7.3 4 8.6 10 14.6l6-6L14.7 7.3 10 12z"
                />
              </svg>
            </button>
            <div
              v-if="zipPickerOpen"
              tabindex="0"
              @keydown="onZipKeydown"
              class="absolute left-0 right-0 z-20 mt-1 rounded border border-slate-300 bg-white text-sm font-normal text-slate-900 shadow-lg focus:outline-none focus:ring-1 focus:ring-slate-400"
            >
              <input
                v-model="zips.filter.value"
                type="text"
                inputmode="numeric"
                maxlength="5"
                autocomplete="off"
                :placeholder="$t('search.filters.countyFilter')"
                class="block w-full rounded-t border-b border-slate-300 p-2 text-xs font-mono text-slate-900 focus:border-slate-500 focus:outline-none"
              />
              <div class="max-h-32 overflow-y-auto p-1">
                <div
                  v-if="zips.displayed.value.length === 0"
                  class="px-2 py-1 text-xs text-slate-500"
                >{{ $t('search.filters.zipcodeNone') }}</div>
                <label
                  v-if="zips.displayed.value.length > 0"
                  class="sticky top-0 z-10 flex items-center gap-2 border-b border-slate-200 bg-slate-50 px-2 py-1 text-xs font-semibold text-slate-700"
                >
                  <input
                    :ref="el => zips.selectAllRef.value = el as HTMLInputElement | null"
                    type="checkbox"
                    :checked="zips.allSelected.value"
                    @change="zips.toggleAll"
                    class="h-3.5 w-3.5"
                  />
                  <span>{{ $t('zipSetter.selectAll', { total: zips.displayed.value.length }) }}</span>
                </label>
                <label
                  v-for="(z, idx) in zips.displayed.value"
                  :key="z.id"
                  class="flex items-center gap-2 rounded px-2 py-0.5 text-xs font-normal hover:bg-slate-50"
                >
                  <input
                    type="checkbox"
                    :checked="zips.selected.value.includes(z.zipcode)"
                    @click="onZipClick($event, idx, z.zipcode)"
                    class="h-3.5 w-3.5"
                  />
                  <span class="font-mono">{{ z.zipcode }}</span>
                </label>
              </div>
            </div>
          </div>
          <span
            v-if="zips.displayed.value.length > 1 && zipPickerOpen"
            class="text-xs font-normal text-slate-500"
          >{{ $t('search.filters.zipcodeShiftHint') }}</span>
        </template>
      </label>
      <label
        v-if="candidateFilterApplicable"
        class="flex flex-col gap-1 text-xs font-semibold text-slate-700"
      >
        {{ $t('search.filters.candidateName') }}
        <input
          v-model="filters.candidateName"
          type="text"
          list="candidate-suggestions"
          autocomplete="off"
          class="rounded border border-slate-300 p-2 text-sm font-normal text-slate-900 focus:border-slate-500 focus:outline-none"
        />
        <datalist id="candidate-suggestions">
          <option v-for="s in suggestions.candidates" :key="s" :value="s" />
        </datalist>
      </label>
      <label class="flex flex-col gap-1 text-xs font-semibold text-slate-700">
        {{ $t('search.filters.type') }}
        <select
          v-model="filters.type"
          class="rounded border border-slate-300 p-2 text-sm font-normal text-slate-900 focus:border-slate-500 focus:outline-none"
        >
          <option value="">{{ $t('search.filters.typeAny') }}</option>
          <option value="Questionnaire">{{ $t('search.filters.typeQuestionnaire') }}</option>
          <option value="Election">{{ $t('search.filters.typeElection') }}</option>
          <option value="BallotMeasure">{{ $t('search.filters.typeBallotMeasure') }}</option>
          <option value="Referendum">{{ $t('search.filters.typeReferendum') }}</option>
        </select>
      </label>
      <label class="flex items-center gap-2 text-xs font-semibold text-slate-700">
        <input
          v-model="filters.excludeNationwide"
          @change="searched && search()"
          type="checkbox"
          class="h-4 w-4 rounded border-slate-300 text-slate-800 focus:ring-slate-500"
          data-test="exclude-nationwide"
        />
        {{ $t('search.filters.excludeNationwide') }}
      </label>
      <label class="flex items-center gap-2 text-xs font-semibold text-slate-700">
        <input
          v-model="filters.includeClosed"
          @change="searched && search()"
          type="checkbox"
          class="h-4 w-4 rounded border-slate-300 text-slate-800 focus:ring-slate-500"
        />
        {{ $t('search.filters.includeClosed') }}
      </label>
      <button
        type="submit"
        :disabled="loading"
        class="h-fit rounded bg-slate-800 px-4 py-2 text-sm text-white hover:bg-slate-900 disabled:cursor-not-allowed disabled:opacity-60"
      >
        {{ loading ? $t('search.searching') : $t('search.search') }}
      </button>
    </form>

    <p v-if="error" class="mb-2 text-sm text-red-700">{{ error }}</p>

    <p v-if="searched && results.length === 0" class="text-sm text-slate-500">
      {{ $t('search.noMatches') }}
    </p>

    <ScrollEnds :end-label="$t('search.scrollToEnd')" :top-label="$t('search.scrollToTop')">
    <fieldset v-if="results.length > 0" class="mb-2 flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-slate-600" data-test="column-chooser">
      <legend class="sr-only">{{ $t('search.columns.legend') }}</legend>
      <span class="font-semibold">{{ $t('search.columns.show') }}</span>
      <label class="inline-flex items-center gap-1"><input v-model="columns.type" type="checkbox" class="h-3.5 w-3.5" />{{ $t('search.table.type') }}</label>
      <label class="inline-flex items-center gap-1"><input v-model="columns.zipcodes" type="checkbox" class="h-3.5 w-3.5" />{{ $t('search.table.zipcodes') }}</label>
      <label v-if="showCreator" class="inline-flex items-center gap-1"><input v-model="columns.creator" type="checkbox" class="h-3.5 w-3.5" />{{ $t('search.table.creator') }}</label>
      <label v-if="showElection" class="inline-flex items-center gap-1"><input v-model="columns.election" type="checkbox" class="h-3.5 w-3.5" />{{ $t('search.table.forElection') }}</label>
      <label class="inline-flex items-center gap-1"><input v-model="columns.responses" type="checkbox" class="h-3.5 w-3.5" />{{ $t('search.table.responses') }}</label>
      <label class="inline-flex items-center gap-1"><input v-model="columns.closes" type="checkbox" class="h-3.5 w-3.5" />{{ $t('search.table.closes') }}</label>
    </fieldset>
    <!-- Phones: one card per poll, so nothing is cut off at the right edge
         (tried 2026-10-25; the sideways-scrolling table below is the fallback).
         Show: still decides which details appear. -->
    <ul v-if="results.length > 0" class="m-0 flex list-none flex-col gap-3 p-0 sm:hidden" data-test="result-cards">
      <li
        v-for="r in sortedResults"
        :key="`card-${r.type}-${r.id}`"
        class="rounded-md border border-slate-200 p-3 text-sm"
        :class="isClosed(r) ? 'text-slate-500' : ''"
      >
        <div class="mb-1 font-semibold text-slate-800">
          {{ r.title }}
          <span v-if="isClosed(r)" class="ml-1 inline-block rounded bg-slate-200 px-1.5 py-0.5 text-xs font-semibold text-slate-700">{{ $t('search.closedBadge') }}</span>
        </div>
        <dl class="m-0 grid grid-cols-[auto_1fr] gap-x-3 gap-y-0.5 text-xs text-slate-600">
          <template v-if="columns.type"><dt>{{ $t('search.table.type') }}</dt><dd class="m-0">{{ typeLabel(r) }}</dd></template>
          <template v-if="columns.zipcodes">
            <dt>{{ $t('search.table.zipcodes') }}</dt>
            <dd class="m-0">
              <template v-if="r.zipcodes.length === 0">{{ r.regionLabel || '—' }}</template>
              <template v-else>
                <span class="font-mono">{{ r.zipcodes[0].code }}</span> ({{ r.zipcodes[0].state }})<template v-if="r.zipcodes.length > 1"> +{{ r.zipcodes.length - 1 }}</template>
              </template>
            </dd>
          </template>
          <template v-if="showCreator && columns.creator && r.creatorEmail">
            <dt>{{ $t('search.table.creator') }}</dt>
            <dd class="m-0 break-all">
              <router-link :to="{ path: '/admin/manage-creators', query: { creator: r.creatorEmail } }" class="text-slate-800 underline">{{ r.creatorEmail }}</router-link>
            </dd>
          </template>
          <template v-if="showElection && columns.election && r.electionTitle"><dt>{{ $t('search.table.forElection') }}</dt><dd class="m-0">{{ r.electionTitle }}</dd></template>
          <template v-if="columns.responses"><dt>{{ $t('search.table.responses') }}</dt><dd class="m-0 tabular-nums">{{ r.respondents ?? 0 }}</dd></template>
          <template v-if="columns.closes">
            <dt>{{ $t('search.table.closes') }}</dt>
            <dd class="m-0">{{ r.closeDate ? new Date(r.closeDate).toLocaleString() : $t('search.noCloseDate') }}</dd>
          </template>
        </dl>
        <div class="mt-2 flex gap-4">
          <router-link :to="`/polls/${routeMap(r.type)}/${r.id}/results`" class="font-semibold text-slate-800 underline">{{ $t('search.viewResults') }}</router-link>
          <router-link v-if="auth.isAuthenticated && !isClosed(r)" :to="voteLink(r)" class="font-semibold text-slate-800 underline">{{ $t('search.vote') }}</router-link>
        </div>
      </li>
    </ul>

    <!-- Wider screens: the table. -->
    <div v-if="results.length > 0" class="hidden sm:block" data-test="results-scroll">
    <table class="w-full border-collapse text-sm">
      <thead>
        <tr class="bg-slate-50 text-left">
          <th @click="toggleSort('title')" class="cursor-pointer select-none border-b border-slate-200 p-2 font-semibold text-slate-700 hover:bg-slate-100">{{ $t('search.table.title') }}{{ sortIndicator('title') }}</th>
          <th v-if="columns.type" @click="toggleSort('type')" class="cursor-pointer select-none border-b border-slate-200 p-2 font-semibold text-slate-700 hover:bg-slate-100">{{ $t('search.table.type') }}{{ sortIndicator('type') }}</th>
          <th v-if="columns.zipcodes" @click="toggleSort('zipcode')" class="cursor-pointer select-none border-b border-slate-200 p-2 font-semibold text-slate-700 hover:bg-slate-100">{{ $t('search.table.zipcodes') }}{{ sortIndicator('zipcode') }}</th>
          <th v-if="showCreator && columns.creator" @click="toggleSort('creator')" class="cursor-pointer select-none border-b border-slate-200 p-2 font-semibold text-slate-700 hover:bg-slate-100">{{ $t('search.table.creator') }}{{ sortIndicator('creator') }}</th>
          <th v-if="showElection && columns.election" @click="toggleSort('election')" class="cursor-pointer select-none border-b border-slate-200 p-2 font-semibold text-slate-700 hover:bg-slate-100">{{ $t('search.table.forElection') }}{{ sortIndicator('election') }}</th>
          <th v-if="columns.responses" @click="toggleSort('responses')" class="cursor-pointer select-none border-b border-slate-200 p-2 font-semibold text-slate-700 hover:bg-slate-100">{{ $t('search.table.responses') }}{{ sortIndicator('responses') }}</th>
          <th v-if="columns.closes" @click="toggleSort('closeDate')" class="cursor-pointer select-none border-b border-slate-200 p-2 font-semibold text-slate-700 hover:bg-slate-100">{{ $t('search.table.closes') }}{{ sortIndicator('closeDate') }}</th>
          <th class="border-b border-slate-200 p-2"></th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="r in sortedResults" :key="`${r.type}-${r.id}`" :class="isClosed(r) ? 'text-slate-500' : ''">
          <td class="border-b border-slate-100 p-2">
            {{ r.title }}
            <span
              v-if="isClosed(r)"
              class="ml-2 inline-block rounded bg-slate-200 px-1.5 py-0.5 text-xs font-semibold text-slate-700"
            >{{ $t('search.closedBadge') }}</span>
          </td>
          <td v-if="columns.type" class="border-b border-slate-100 p-2">{{ typeLabel(r) }}</td>
          <td v-if="columns.zipcodes" class="border-b border-slate-100 p-2 font-mono text-xs">
            <template v-if="r.zipcodes.length === 0">
              <span v-if="r.regionLabel" class="text-slate-700">{{ r.regionLabel }}</span>
              <template v-else>—</template>
            </template>
            <template v-else-if="r.zipcodes.length === 1">
              {{ r.zipcodes[0].code }} <span class="text-slate-500">({{ r.zipcodes[0].state }})</span>
            </template>
            <template v-else>
              <span class="relative inline-block">
                {{ r.zipcodes[0].code }}
                <span class="text-slate-500">({{ r.zipcodes[0].state }})</span>,
                <button
                  type="button"
                  data-zip-trigger
                  @click="toggleExpand(r, $event)"
                  class="ml-0.5 rounded px-1 font-semibold text-slate-800 hover:bg-slate-100 focus:outline-none focus:ring focus:ring-slate-400"
                  :title="t('search.showMore', { n: r.zipcodes.length - 1 })"
                  :aria-expanded="expandedKey === rowKey(r)"
                >…</button>
                <span class="ml-0.5 text-slate-500">+{{ r.zipcodes.length - 1 }}</span>

                <!-- Anchored popover; closes on outside-click or Esc -->
                <div
                  v-if="expandedKey === rowKey(r)"
                  data-zip-popover
                  role="dialog"
                  class="z-20 mt-1 w-56 rounded-md border border-slate-300 bg-white shadow-lg sm:absolute sm:left-0 sm:top-full"
                >
                  <header class="flex items-center justify-between border-b border-slate-200 px-3 py-2">
                    <span class="text-xs font-semibold text-slate-700">
                      {{ $t('search.additionalZipcodes', { n: r.zipcodes.length - 1 }) }}
                    </span>
                    <button
                      type="button"
                      @click.stop="closeExpanded"
                      class="rounded p-0.5 text-slate-500 hover:bg-slate-100 hover:text-slate-800 focus:outline-none focus:ring focus:ring-slate-400"
                      :aria-label="$t('common.close')"
                    >
                      <svg
                        xmlns="http://www.w3.org/2000/svg"
                        viewBox="0 0 20 20"
                        class="h-4 w-4"
                        aria-hidden="true"
                      >
                        <path
                          fill="currentColor"
                          d="M5.7 4.3 4.3 5.7 8.6 10l-4.3 4.3 1.4 1.4L10 11.4l4.3 4.3 1.4-1.4L11.4 10l4.3-4.3-1.4-1.4L10 8.6 5.7 4.3z"
                        />
                      </svg>
                    </button>
                  </header>
                  <ul
                    class="m-0 list-none overflow-y-auto p-0"
                    :style="{ maxHeight: '33vh' }"
                  >
                    <li
                      v-for="z in r.zipcodes.slice(1)"
                      :key="z.code"
                      class="flex justify-between border-b border-slate-100 px-3 py-1.5 last:border-b-0"
                    >
                      <span class="font-mono">{{ z.code }}</span>
                      <span class="text-slate-500">{{ z.state }}</span>
                    </li>
                  </ul>
                </div>
              </span>
            </template>
          </td>
          <td v-if="showCreator && columns.creator" class="border-b border-slate-100 p-2" data-test="creator">
            <router-link
              v-if="r.creatorEmail"
              :to="{ path: '/admin/manage-creators', query: { creator: r.creatorEmail } }"
              :title="r.creatorEmail"
              class="text-slate-800 underline"
            >{{ shortEmail(r.creatorEmail) }}</router-link>
          </td>
          <td v-if="showElection && columns.election" class="border-b border-slate-100 p-2" data-test="for-election">
            <span v-if="r.electionTitle" :title="r.electionTitle">{{ shortTitle(r.electionTitle) }}</span>
          </td>
          <td v-if="columns.responses" class="border-b border-slate-100 p-2 tabular-nums" data-test="responses">{{ r.respondents ?? 0 }}</td>
          <td v-if="columns.closes" class="border-b border-slate-100 p-2">
            {{ r.closeDate ? new Date(r.closeDate).toLocaleString() : $t('search.noCloseDate') }}
          </td>
          <td class="border-b border-slate-100 p-2">
            <div class="flex gap-3 whitespace-nowrap">
              <router-link
                :to="`/polls/${routeMap(r.type)}/${r.id}/results`"
                class="text-slate-800 underline"
              >
                {{ $t('search.viewResults') }}
              </router-link>
              <router-link
                v-if="auth.isAuthenticated && !isClosed(r)"
                :to="voteLink(r)"
                class="text-slate-800 underline"
              >
                {{ $t('search.vote') }}
              </router-link>
            </div>
          </td>
        </tr>
      </tbody>
    </table>
    </div>
    </ScrollEnds>
  </div>
</template>
