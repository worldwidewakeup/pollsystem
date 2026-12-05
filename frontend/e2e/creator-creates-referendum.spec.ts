import { test, expect } from '@playwright/test'
import { clearMailpit } from './mailpit'
import {
  API,
  BASE,
  STATE_INPUT,
  type Location,
  createElectionAs,
  devToken,
  hold,
  resolveLocation,
  seedUser,
  signInSeededUser,
} from './seed'

// Actor: creator, then voters. Journey (Referendum, 2026-12-05): a referendum
// is a ballot measure with its own area and no election. The creator builds one
// for the resolved state in the poll wizard and publishes it by itself; the
// dashboard calls it a Referendum; "Add to an election…" copies it onto the
// creator's election as a draft ballot measure with 0 votes. A resident votes
// on it on its own page; someone from another state is refused.
//
// Read-mostly: everyone is seeded via the API, so per convention no pre-wipe.
test.describe(`creator creates a referendum (${STATE_INPUT.toLowerCase()})`, () => {
  let creator = ''
  let resident = ''
  let outsider = ''
  let electionId = 0
  let loc: Location
  const stamp = Date.now()
  const electionTitle = `E2E Referendum Parent ${stamp}`
  const title = `E2E Referendum ${stamp}`
  const effectiveDate = new Date(Date.now() + 60 * 24 * 3600 * 1000).toISOString().slice(0, 10)

  test.beforeAll(async () => {
    loc = await resolveLocation()
    creator = (await seedUser({ access: 'CREATOR', zipcode: loc.zipcode })).email
    resident = (await seedUser({ zipcode: loc.zipcode })).email
    outsider = (await seedUser({ zipcode: loc.stateName === 'California' ? '80202' : '90001' })).email
    const election = await createElectionAs(creator, electionTitle, { scopeLevel: 'STATE', regionIds: [loc.stateId] }, { publish: false })
    expect(election.ok, `seed election: ${election.status} ${election.message ?? ''}`).toBe(true)
    electionId = election.id!
  })

  test('builds and publishes it, copies it onto an election, residents vote', async ({ page, browser }) => {
    test.setTimeout(200_000)
    await clearMailpit()

    // 1. The creator builds a statewide referendum, no Parent Election.
    await signInSeededUser(page, creator)
    await page.goto(`${BASE}/creator/polls/new`)
    await expect(page.getByRole('heading', { name: 'Create New Poll' })).toBeVisible({ timeout: 15_000 })
    await page.getByRole('button', { name: 'Referendum' }).click()
    await expect(page.getByLabel('Parent Election (optional)')).toBeVisible({ timeout: 15_000 })
    await page.getByLabel('Title', { exact: true }).fill(title)
    await page.getByLabel('Summary').fill(`Seeded by the creator-creates-referendum e2e for ${loc.stateName}.`)
    await page.getByLabel('Effective date').fill(effectiveDate)
    await page.getByRole('radio', { name: 'Whole state(s)' }).check()
    await page.getByRole('checkbox', { name: new RegExp('^' + loc.stateName) }).check()
    await hold(page)

    // 2. Publish: a referendum goes live by itself.
    await page.getByRole('button', { name: 'Publish', exact: true }).click()
    await expect(page.getByText('Published!')).toBeVisible({ timeout: 30_000 })
    await expect(page).toHaveURL(/\/creator\/dashboard/, { timeout: 15_000 })
    const row = page.locator('tr', { hasText: title })
    await expect(row).toContainText('Referendum', { timeout: 15_000 })
    await expect(row).toContainText('PUBLISHED')

    // 3. "Add to an election…" copies it onto the creator's (draft) election.
    await row.getByRole('button', { name: 'Add to an election…' }).click()
    const dialog = page.getByRole('dialog')
    await dialog.getByLabel('Election').selectOption({ label: `${electionTitle} (DRAFT)` })
    await dialog.getByRole('button', { name: 'Add copy' }).click()
    await expect(dialog.getByText(`Added to “${electionTitle}”`)).toBeVisible({ timeout: 15_000 })
    await hold(page)
    await dialog.getByRole('button', { name: 'Close' }).click()

    const auth = { Authorization: `Bearer ${await devToken(creator)}` }
    const hits = (await (await fetch(`${API}/api/polls/search?${new URLSearchParams({ title })}`)).json()) as Array<{
      id: number; type: string; title: string; regionLabel: string; referendum: boolean; electionId: number | null
    }>
    const hit = hits.find((h) => h.title === title && h.referendum)
    expect(hit, 'referendum in search results').toBeTruthy()
    expect(hit!.regionLabel).toBe(loc.stateName)
    expect(hit!.electionId).toBeNull()
    const ref = (await (await fetch(`${API}/api/polls/ballot-measures/${hit!.id}`, { headers: auth })).json()) as {
      copies: Array<{ id: number; electionId: number; status: string }>
    }
    expect(ref.copies).toHaveLength(1)
    expect(ref.copies[0].electionId).toBe(electionId)
    expect(ref.copies[0].status).toBe('DRAFT')

    // 4. A resident votes on its own page (no redirect to an election).
    const voter = await browser.newPage()
    try {
      await signInSeededUser(voter, resident)
      await voter.goto(`${BASE}/polls/ballot-measure/${hit!.id}`)
      await expect(voter.getByRole('heading', { name: title })).toBeVisible({ timeout: 15_000 })
      await expect(voter.getByText(`people who live in ${loc.stateName}`)).toBeVisible()
      await voter.getByRole('radio', { name: 'Yes' }).check()
      await voter.getByRole('button', { name: 'Submit vote' }).click()
      await expect(voter.getByText('Your vote is saved.')).toBeVisible({ timeout: 15_000 })
      await hold(voter)
    } finally {
      await voter.close()
    }

    // 5. Someone from another state can't.
    const other = await browser.newPage()
    try {
      await signInSeededUser(other, outsider)
      await other.goto(`${BASE}/polls/ballot-measure/${hit!.id}`)
      await other.getByRole('radio', { name: 'No' }).check()
      await other.getByRole('button', { name: 'Submit vote' }).click()
      await expect(other.getByText("Only people who live in this referendum's area can vote on it.")).toBeVisible({ timeout: 15_000 })
      await hold(other)
    } finally {
      await other.close()
    }
  })
})
