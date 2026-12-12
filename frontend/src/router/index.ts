import { createRouter, createWebHistory } from 'vue-router'
import type { RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { AccessLevel } from '@/types'

const routes: RouteRecordRaw[] = [
  // Public routes
  {
    path: '/',
    name: 'Home',
    component: () => import('@/views/HomeView.vue')
  },
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/LoginView.vue')
  },
  {
    path: '/register',
    name: 'Register',
    component: () => import('@/views/RegisterView.vue')
  },
  {
    // Redemption landing page — Mailpit/SendGrid magic-link URLs point here.
    path: '/auth/magic-link',
    name: 'MagicLink',
    component: () => import('@/views/MagicLinkView.vue')
  },
  {
    // Payment-first users (provisioned from a Stripe checkout) land here to
    // supply phone + zipcode before they can participate. Requires auth but is
    // exempt from the profile-completeness guard below (else it'd loop).
    path: '/complete-profile',
    name: 'CompleteProfile',
    component: () => import('@/views/CompleteProfileView.vue'),
    meta: { requiresAuth: true }
  },
  {
    path: '/polls/:type/:id/results',
    name: 'PollResults',
    component: () => import('@/views/PollResultsView.vue')
  },
  // Where a poll's respondents live (public, like results; 2026-12-04), linked from every results page.
  {
    path: '/polls/:type/:id/results/map',
    name: 'RespondentMap',
    component: () => import('@/views/RespondentMapView.vue')
  },
  // A state's district map (public, like results), linked from its midterm results pages.
  {
    path: '/maps/:state',
    name: 'StateMap',
    component: () => import('@/views/StateMapView.vue')
  },

  // Poll search is public — anonymous users see results-only links per row;
  // signed-in users also get a "Vote / Open" link into the detail page.
  {
    path: '/polls/search',
    name: 'PollSearch',
    component: () => import('@/views/PollSearchView.vue')
  },

  // Help library (docs/manual). Public; pages for higher access levels are
  // filtered in the view, so a signed-out visitor is asked to sign in.
  {
    path: '/help',
    name: 'Help',
    component: () => import('@/views/HelpView.vue')
  },
  {
    path: '/help/:section/:slug',
    name: 'HelpPage',
    component: () => import('@/views/HelpView.vue')
  },

  // User routes (requires USER+)
  {
    path: '/polls/:type/:id',
    name: 'PollDetail',
    component: () => import('@/views/PollDetailView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.USER }
  },
  {
    path: '/creator/request',
    name: 'CreatorRequest',
    component: () => import('@/views/CreatorRequestView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.USER }
  },
  {
    path: '/admin-request',
    name: 'AdminRequest',
    component: () => import('@/views/AdminRequestView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.CREATOR }
  },

  // Creator routes (requires CREATOR+)
  {
    path: '/creator/dashboard',
    name: 'CreatorDashboard',
    component: () => import('@/views/creator/DashboardView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.CREATOR }
  },
  {
    path: '/creator/polls/new',
    name: 'CreatePoll',
    component: () => import('@/views/creator/CreatePollView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.CREATOR }
  },
  {
    path: '/creator/polls/:type/:id/edit',
    name: 'EditPoll',
    component: () => import('@/views/creator/EditPollView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.CREATOR }
  },
  {
    // Creator reports, phase 2: one poll's report (creator or super only, enforced by the API).
    path: '/creator/polls/:type/:id/report',
    name: 'PollReport',
    component: () => import('@/views/creator/PollReportView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.CREATOR }
  },

  // Admin routes (requires ADMIN+)
  {
    path: '/admin/dashboard',
    name: 'AdminDashboard',
    component: () => import('@/views/admin/DashboardView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.ADMIN }
  },
  {
    path: '/admin/creator-requests',
    name: 'CreatorRequests',
    component: () => import('@/views/admin/CreatorRequestsView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.ADMIN }
  },
  {
    path: '/admin/creator-requests/:id',
    name: 'CreatorRequestDetail',
    component: () => import('@/views/admin/CreatorRequestDetailView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.ADMIN }
  },
  {
    // Terms of Service, Privacy Policy, Cancellation and Refund Policy (public).
    path: '/legal/:page',
    name: 'Legal',
    component: () => import('@/views/LegalView.vue')
  },
  // Local development only: in a production build this is an empty list, so
  // the page isn't bundled at all (the backend part is local-profile only).
  ...(import.meta.env.DEV
    ? [{ path: '/dev/settings', name: 'DevSettings', component: () => import('@/views/dev/DevSettingsView.vue') }]
    : []),
  {
    // "View past ballots": every poll the signed-in member has answered.
    path: '/my-ballots',
    name: 'MyBallots',
    component: () => import('@/views/MyBallotsView.vue'),
    meta: { requiresAuth: true }
  },
  {
    // A poll's history: creators (their own polls), admins (their area), supers.
    path: '/history',
    name: 'History',
    component: () => import('@/views/HistoryView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.CREATOR }
  },
  {
    // One History entry's Before / Now.
    path: '/history/diff/:id',
    name: 'HistoryDiff',
    component: () => import('@/views/HistoryDiffView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.CREATOR }
  },
  {
    path: '/admin/manage-creators',
    name: 'ManageCreators',
    component: () => import('@/views/admin/ManageCreatorsView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.ADMIN }
  },
  {
    path: '/admin/manage-polls',
    name: 'ManagePolls',
    component: () => import('@/views/admin/ManagePollsView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.ADMIN }
  },

  // Super routes (requires SUPER)
  {
    path: '/super/dashboard',
    name: 'SuperDashboard',
    component: () => import('@/views/super/DashboardView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.SUPER }
  },
  {
    path: '/super/admin-requests',
    name: 'SuperAdminRequests',
    component: () => import('@/views/super/AdminRequestsView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.SUPER }
  },
  {
    path: '/super/ip-management',
    name: 'IpManagement',
    component: () => import('@/views/super/IpManagementView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.SUPER }
  },
  {
    path: '/super/poll-templates',
    name: 'PollTemplates',
    component: () => import('@/views/super/PollTemplatesView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.SUPER }
  },
  {
    path: '/super/possible-bots',
    name: 'PossibleBots',
    component: () => import('@/views/super/PossibleBotsView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.SUPER }
  },
  {
    path: '/super/manage-users',
    name: 'ManageUsers',
    component: () => import('@/views/super/ManageUsersView.vue'),
    meta: { requiresAuth: true, minAccess: AccessLevel.SUPER }
  },
  // Retired 2026-10-28: Admin > Manage Polls edits title, summary, status and
  // close date for supers too. Old links land there.
  { path: '/super/manage-polls', redirect: '/admin/manage-polls' },

  // Catch-all
  {
    path: '/:pathMatch(.*)*',
    name: 'NotFound',
    component: () => import('@/views/NotFoundView.vue')
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

/**
 * A tab opened before a deploy asks for page files by their old names. The
 * host answers a missing file with the home page, so the import fails and the
 * click used to do nothing (2026-11-06, Manage Polls' History link on
 * staging). Instead, load the address afresh, which gets the current build.
 * At most once a minute, so a real outage can't cause a reload loop.
 */
const STALE_KEY = 'staleBuildReloadAt'
export function isStaleBuildError(err: unknown): boolean {
  const msg = String((err as { message?: string })?.message ?? err)
  return /Failed to fetch dynamically imported module|error loading dynamically imported module|Importing a module script failed|Unable to preload CSS|is not a valid JavaScript MIME type/i.test(msg)
}
function reloadOnce(path: string): boolean {
  try {
    const last = Number(sessionStorage.getItem(STALE_KEY) ?? 0)
    if (Date.now() - last < 60_000) return false
    sessionStorage.setItem(STALE_KEY, String(Date.now()))
  } catch { /* storage blocked: reload anyway, once per page load */ }
  window.location.assign(path)
  return true
}
// The router knows where the click was going, so the reload lands there (Vite's
// own preload-error event only knows the current page).
router.onError((err, to) => {
  if (isStaleBuildError(err)) reloadOnce(to.fullPath)
})

// Access level hierarchy for comparison
const accessHierarchy: Record<AccessLevel, number> = {
  [AccessLevel.VIEWER]: 0,
  [AccessLevel.USER]: 1,
  [AccessLevel.CREATOR]: 2,
  [AccessLevel.ADMIN]: 3,
  [AccessLevel.SUPER]: 4
}

// Navigation guard for auth and role checking
router.beforeEach(async (to, _from, next) => {
  const authStore = useAuthStore()

  // On a hard refresh, the token is rehydrated from localStorage but the
  // user object isn't — fetch it before deciding, otherwise isAuthenticated
  // is false on the very first navigation and the guard bounces to /login.
  if (authStore.token && !authStore.user) {
    await authStore.fetchUser()
  }

  if (to.meta.requiresAuth && !authStore.isAuthenticated) {
    next({ name: 'Login', query: { redirect: to.fullPath } })
    return
  }

  // A payment-first user must finish their profile (phone + zipcode) before any
  // authenticated action — participation depends on their zipcode. Viewing is
  // public (no requiresAuth), so this only gates the "do something" routes.
  if (
    to.meta.requiresAuth &&
    authStore.isAuthenticated &&
    authStore.user &&
    !authStore.user.profileComplete &&
    to.name !== 'CompleteProfile'
  ) {
    next({ name: 'CompleteProfile', query: { redirect: to.fullPath } })
    return
  }

  if (to.meta.minAccess) {
    const requiredLevel = accessHierarchy[to.meta.minAccess as AccessLevel]
    const userLevel = accessHierarchy[authStore.user?.access ?? AccessLevel.VIEWER]

    if (userLevel < requiredLevel) {
      next({ name: 'Home' })
      return
    }
  }

  next()
})

export default router
