import { test, expect } from '@playwright/test'
import { API, BASE, createElectionAs, devToken, hold, seedUser } from './seed'

// Actor: viewer (a guest). Journey (results by place, 2026-12-05): the results
// map shows how each place voted. A nationwide election with two races gets 4
// voters in Denver (Democratic governor, Republican senator) and 4 in Whatcom
// County, WA (the other way round). A guest opens the map: the bubbles are
// labelled by party in Number and Percent, a click on Washington zooms in and
// shows its numbers, the race picker switches to the Senate race, Locations
// shows plain counts, and the results page no longer has the Finder.
//
// Read-mostly: everyone is seeded via the API, so per convention no pre-wipe.
test.describe('viewer reads the results map', () => {
  const stamp = Date.now()
  const title = `E2E Results Map ${stamp}`
  let electionId = 0

  test.beforeAll(async () => {
    const creator = (await seedUser({ access: 'CREATOR', zipcode: '80202' })).email
    const e = await createElectionAs(creator, title, { scopeLevel: 'NATIONAL' }, {
      candidates: [
        { name: 'Ann Gov', affiliation: 'Democratic', officeName: 'Governor' },
        { name: 'Bob Gov', affiliation: 'Republican', officeName: 'Governor' },
        { name: 'Cat Sen', affiliation: 'Democratic', officeName: 'Senator' },
        { name: 'Dan Sen', affiliation: 'Republican', officeName: 'Senator' },
      ],
    })
    expect(e.ok, `seed election: ${e.status} ${e.message ?? ''}`).toBe(true)
    electionId = e.id!
    const auth0 = { Authorization: `Bearer ${await devToken(creator)}` }
    const detail = (await (await fetch(`${API}/api/polls/elections/${electionId}`, { headers: auth0 })).json()) as {
      candidates: Array<{ id: number; name: string }>
    }
    async function vote(zip: string, n: number, picks: string[]) {
      for (let i = 0; i < n; i++) {
        const voter = (await seedUser({ zipcode: zip })).email
        const res = await fetch(`${API}/api/polls/elections/${electionId}/responses`, {
          method: 'POST',
          headers: { Authorization: `Bearer ${await devToken(voter)}`, 'Content-Type': 'application/json' },
          body: JSON.stringify({ answers: detail.candidates.map((c) => ({ candidateId: c.id, response: picks.includes(c.name) })) }),
        })
        expect(res.ok, `vote: ${res.status}`).toBe(true)
      }
    }
    // Totals on a step boundary (8): results update in steps during e2e runs.
    await vote('80202', 4, ['Ann Gov', 'Dan Sen'])
    await vote('98225', 4, ['Bob Gov', 'Cat Sen'])
  })

  test('labels places by party, zooms, switches race and mode; the Finder is gone', async ({ page }) => {
    test.setTimeout(120_000)

    // The results page: no Finder, a link to the map.
    await page.goto(`${BASE}/polls/election/${electionId}/results`)
    await expect(page.getByRole('heading', { name: new RegExp(title) })).toBeVisible({ timeout: 15_000 })
    await expect(page.getByRole('button', { name: 'Apply' })).toHaveCount(0)
    await page.locator('[data-test="respondent-map-link"]').click()

    // The map opens on the first race, in Number.
    await expect(page.getByRole('heading', { name: 'Results by place' })).toBeVisible({ timeout: 15_000 })
    await expect(page.locator('[data-test="map-choice"]')).toHaveValue(/\d+/)
    await expect(page.locator('[data-test="map-choice"]').locator('option:checked')).toHaveText('Governor')
    await expect(page.locator('[data-test="bubble-label-08"]')).toHaveText('Dem. 4', { timeout: 15_000 })
    await expect(page.locator('[data-test="bubble-label-53"]')).toHaveText('Rep. 4')
    await hold(page)

    // Percent.
    await page.getByText('Percent', { exact: true }).click()
    await expect(page.locator('[data-test="bubble-label-08"]')).toHaveText('Dem. 100%')
    await expect(page).toHaveURL(/show=percent/)

    // Click Washington: it zooms in and shows the state's numbers; Whatcom has its own bubble.
    await page.locator('[data-test="bubble-53"]').click()
    await expect(page.locator('[data-test="map-place"]')).toHaveText('Washington')
    const panel = page.locator('[data-test="map-picked"]')
    await expect(panel).toContainText('Washington')
    await expect(panel).toContainText('4 respondents live here')
    await expect(panel).toContainText('Republican')
    await page.locator('[data-test="bubble-53073"]').click()
    await expect(panel).toContainText('Whatcom, WA')
    await expect(panel).toContainText('(100%)')
    await hold(page)

    // The Senate race: Whatcom went Democratic there.
    await page.locator('[data-test="map-choice"]').selectOption({ label: 'Senator' })
    await expect(page.locator('[data-test="bubble-label-53073"]')).toHaveText('Dem. 100%', { timeout: 15_000 })

    // Locations: plain counts in the bubbles.
    await page.getByText('Locations', { exact: true }).click()
    await expect(page.locator('[data-test="bubble-53073"]')).toContainText('4')
    await expect(page.locator('[data-test="map-legend"]')).toHaveCount(0)
    await hold(page)
  })

  // One voter outside a California poll's area would be given away by
  // subtraction, so with everyone included nothing can show (2026-12-05):
  // the map opens on the poll's own area and says so; including everyone
  // explains the empty map and offers the way back; any state still zooms.
  test('an empty map explains itself, opens on the poll area, and any state zooms', async ({ page }) => {
    test.setTimeout(120_000)
    const creator = (await seedUser({ access: 'CREATOR', zipcode: '90001' })).email
    const caTitle = `E2E Results Map CA ${stamp}`
    const e = await createElectionAs(creator, caTitle, { scopeLevel: 'STATE', regionIds: [5] }, {
      candidates: [{ name: 'Eve Rep', affiliation: 'Democratic', officeName: 'Representative' }],
    })
    expect(e.ok, `seed election: ${e.status} ${e.message ?? ''}`).toBe(true)
    const auth0 = { Authorization: `Bearer ${await devToken(creator)}` }
    const detail = (await (await fetch(`${API}/api/polls/elections/${e.id}`, { headers: auth0 })).json()) as { candidates: Array<{ id: number }> }
    // 7 in Los Angeles, 1 in Whatcom: 8, a step boundary.
    for (const zip of ['90002', '90003', '90004', '90301', '90501', '90011', '90012', '98264']) {
      const voter = (await seedUser({ zipcode: zip })).email
      const res = await fetch(`${API}/api/polls/elections/${e.id}/responses`, {
        method: 'POST',
        headers: { Authorization: `Bearer ${await devToken(voter)}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ answers: detail.candidates.map((c) => ({ candidateId: c.id, response: true })) }),
      })
      expect(res.ok, `vote: ${res.status}`).toBe(true)
    }

    // (c) Opens on the poll's area, zoomed into California, and says why.
    await page.goto(`${BASE}/polls/election/${e.id}/results/map?within=1&outside=1`)
    await expect(page.locator('[data-test="map-auto-narrowed"]')).toBeVisible({ timeout: 15_000 })
    await expect(page.locator('[data-test="map-outside"]')).not.toBeChecked()
    await expect(page.locator('[data-test="map-place"]')).toHaveText('California')
    await expect(page.locator('[data-test="bubble-06037"]')).toBeVisible()
    await hold(page)

    // (a) Including everyone: the empty map explains itself, with the way back.
    await page.locator('[data-test="map-outside"]').check()
    await expect(page.locator('[data-test="map-empty"]')).toContainText('None of the 8 respondents')
    await expect(page.locator('[data-test="map-auto-narrowed"]')).toHaveCount(0)
    await hold(page)
    await page.locator('[data-test="map-only-within"]').click()
    await expect(page.locator('[data-test="map-outside"]')).not.toBeChecked()
    await expect(page.locator('[data-test="bubble-06037"]')).toBeVisible({ timeout: 15_000 })

    // (b) Any state zooms in, even with nothing to show there.
    await page.locator('[data-test="map-back"]').click()
    await page.locator('[data-test="map-outside"]').check()
    await expect(page.locator('[data-test="map-empty"]')).toBeVisible({ timeout: 15_000 })
    await page.locator('path[data-state="06"]').click()
    await expect(page.locator('[data-test="map-place"]')).toHaveText('California')
    await expect(page.locator('[data-test="map-empty"]')).toBeVisible()   // the reason stays in view
    await page.locator('[data-test="map-back"]').click()
    // A state with no respondents at all, with the in-area view showing California.
    await page.locator('[data-test="map-only-within"]').click()
    await page.locator('[data-test="map-back"]').click()
    await page.locator('path[data-state="48"]').click()
    await expect(page.locator('[data-test="map-place"]')).toHaveText('Texas')
    await expect(page.locator('[data-test="map-zoomed-empty"]')).toContainText('No place in Texas')
    await hold(page)
  })
})
