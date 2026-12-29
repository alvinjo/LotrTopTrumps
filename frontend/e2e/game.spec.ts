import { expect, test, type Browser, type Page } from '@playwright/test'
import { readFile } from 'node:fs/promises'

async function newPlayer(browser: Browser, options = {}): Promise<Page> {
  return (await browser.newContext(options)).newPage()
}

async function create(page: Page, name: string): Promise<string> {
  await page.goto('/')
  await page.getByLabel('Your name').fill(name)
  await page.getByRole('button', { name: 'Create a lobby' }).click()
  return page.getByLabel('Invite link').inputValue()
}

async function join(page: Page, invite: string, name: string) {
  await page.goto(invite)
  await page.getByLabel('Your name').fill(name)
  await page.getByRole('button', { name: 'Join lobby' }).click()
  await expect(page.getByRole('heading', { name: 'Players' })).toBeVisible()
}

const finished = (page: Page) => page.getByRole('list', { name: 'Final standings' })

/** Everyone picks and continues whenever they can, until the game ends. */
async function playToTheEnd(pages: Page[], afterEachPick = async (_picks: number) => {}) {
  let picks = 0
  while (!(await finished(pages[0]!).isVisible())) {
    for (const page of pages) {
      const button = page.getByRole('button', { name: 'Age, highest wins' })
      if (await button.isVisible()) {
        await button.click({ timeout: 1000 }).catch(() => {})
        await afterEachPick(++picks)
      }
      const next = page.getByRole('button', { name: 'Continue' })
      if (await next.isVisible()) await next.click({ timeout: 1000 }).catch(() => {})
    }
    await pages[0]!.waitForTimeout(50)
  }
}

async function expectToFit(page: Page) {
  const extra = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
  expect(extra, 'page is wider than the screen').toBeLessThanOrEqual(0)
}

test('two players play a full game with a refresh in the middle, then a rematch', async ({ browser }) => {
  const alice = await newPlayer(browser)
  const bob = await newPlayer(browser)
  const errors: string[] = []
  for (const page of [alice, bob]) page.on('pageerror', e => errors.push(e.message))

  const invite = await create(alice, 'Alice')
  await join(bob, invite, 'Bob')
  await alice.getByLabel('Rounds').selectOption('10')
  await expect(bob.getByLabel('Rounds')).toHaveValue('10')
  await expect(bob.getByLabel('Rounds')).toBeDisabled()
  await alice.getByRole('button', { name: 'Start game' }).click()

  await playToTheEnd([alice, bob], async picks => {
    if (picks === 3) {
      await bob.reload()
      await expect(bob.getByText(/Round \d+ of 10/)).toBeVisible()
    }
  })
  await expect(finished(bob)).toBeVisible()
  await expect(finished(bob).getByRole('listitem')).toHaveCount(2)

  await alice.getByRole('button', { name: 'Play again' }).click()
  await expect(bob.getByText('Round 1 of 10')).toBeVisible()
  expect(errors).toEqual([])
})

test('a stranger joins from the public list', async ({ browser }) => {
  const host = await newPlayer(browser)
  const guest = await newPlayer(browser)
  await create(host, 'Open Olga')
  await host.getByLabel('Who can join').selectOption('PUBLIC')
  await guest.goto('/')
  await guest.getByLabel('Your name').fill('Passer by')
  await guest.getByRole('button', { name: "Join Open Olga's lobby" }).click()
  await expect(host.getByText('Passer by')).toBeVisible()
})

test('everyone has to continue after a round, and low can be turned off', async ({ browser }) => {
  const alice = await newPlayer(browser)
  const bob = await newPlayer(browser)
  await join(bob, await create(alice, 'Alice'), 'Bob')
  await alice.getByLabel('Players can pick').selectOption('High only')
  await expect(bob.getByLabel('Players can pick')).toHaveValue('high')
  await alice.getByRole('button', { name: 'Start game' }).click()

  await expect(alice.getByText(/^\d+'\d+"$/)).toBeVisible()
  await expect(alice.getByRole('button', { name: 'lowest wins' })).toHaveCount(0)
  await alice.getByRole('button', { name: 'Height, highest wins' }).click()
  await expect(bob.getByText('Alice picked height, highest wins.')).toBeVisible()
  // Both whole cards are shown, with only the stat that was compared highlighted
  for (const page of [alice, bob]) {
    const cards = page.getByRole('article')
    await expect(cards).toHaveCount(2)
    for (const card of await cards.all()) {
      await expect(card.getByRole('listitem')).toHaveCount(6)
      await expect(card.locator('[aria-current]')).toHaveCount(1)
      await expect(card.locator('[aria-current]')).toContainText(/^Height\d+'\d+"$/)
    }
  }

  await alice.getByRole('button', { name: 'Continue' }).click()
  await expect(alice.getByText('Waiting for Bob')).toBeVisible()
  await expect(bob.getByRole('button', { name: 'Continue' })).toBeVisible()
  await bob.getByRole('button', { name: 'Continue' }).click()
  await expect(alice.getByText('Round 2 of 20')).toBeVisible()
  await expect(alice.getByRole('timer')).toBeVisible()
})

test('the host can upload a deck, look through it and play with it', async ({ browser }) => {
  const alice = await newPlayer(browser)
  const bob = await newPlayer(browser)
  await join(bob, await create(alice, 'Alice'), 'Bob')
  const upload = (json: string) => alice.getByLabel('Deck file')
    .setInputFiles({ name: 'deck.json', mimeType: 'application/json', buffer: Buffer.from(json) })

  await upload('{"name": "Broken"}')
  await expect(alice.getByText('The deck needs a list of cards')).toBeVisible()
  await upload(' '.repeat(300 * 1024))
  await expect(alice.getByText('bigger than 256 KB')).toBeVisible()

  const [download] = await Promise.all([
    alice.waitForEvent('download'), alice.getByRole('link', { name: 'Download an example' }).click()])
  await alice.getByLabel('Deck file').setInputFiles({
    name: 'Zoo & friends.csv', mimeType: 'text/csv', buffer: await readFile(await download.path()) })
  await expect(alice.getByRole('combobox', { name: /^Deck/ })).toHaveValue('uploaded')
  await expect(alice.locator('option:checked', { hasText: 'Zoo & friends' })).toHaveCount(1)
  await expect(alice.getByText("That deck can't be used")).toBeHidden()

  await bob.getByText('See all 12 cards').click()
  await expect(bob.getByRole('row', { name: /Blue whale/ })).toContainText(`90'0"`)
  await expect(bob.getByRole('button', { name: 'Upload your own deck' })).toHaveCount(0)
  await expect(alice.locator('option', { hasText: 'listed publicly' })).toBeDisabled()

  await alice.getByRole('button', { name: 'Start game' }).click()
  await alice.getByRole('button', { name: 'Top speed, highest wins' }).click()
  await expect(bob.getByText('Alice picked top speed, highest wins.')).toBeVisible()
})

test('a deck cannot be uploaded to a public lobby', async ({ browser }) => {
  const alice = await newPlayer(browser)
  await create(alice, 'Alice')
  await alice.getByLabel('Who can join').selectOption('PUBLIC')
  await expect(alice.getByRole('button', { name: 'Upload your own deck' })).toBeDisabled()
  await expect(alice.getByText('Only for private lobbies')).toBeVisible()
})

test('the longest possible deck text fits a small phone', async ({ browser }, info) => {
  const phone = { viewport: { width: 320, height: 640 }, deviceScaleFactor: 2 }
  const alice = await newPlayer(browser, phone)
  const bob = await newPlayer(browser, phone)
  await join(bob, await create(alice, 'Alice'), 'Bob')
  const long = (length: number, end: string | number) => `${'W'.repeat(length - String(end).length)}${end}`
  const attributes = Array.from({ length: 8 }, (_, i) => ({ id: `a${i}`, label: long(20, i), unit: long(10, i) }))
  const cards = Array.from({ length: 12 }, (_, i) => ({
    name: long(40, i), group: long(30, i),
    stats: Object.fromEntries(attributes.map(a => [a.id, 999_999_999 - i])),
  }))
  await alice.getByLabel('Deck file').setInputFiles({
    name: 'long.json', mimeType: 'application/json',
    buffer: Buffer.from(JSON.stringify({ name: long(40, ''), attributes, cards })),
  })
  await alice.getByText('See all 12 cards').click()
  await expect(alice.getByRole('row')).toHaveCount(13)
  await expectToFit(alice)
  await alice.screenshot({ path: info.outputPath('lobby.png'), fullPage: true })
  await alice.getByRole('button', { name: 'Start game' }).click()
  await expect(alice.getByText('Your turn')).toBeVisible()
  await expectToFit(alice)
  await alice.waitForTimeout(300)
  await alice.screenshot({ path: info.outputPath('turn.png'), fullPage: true })
  await alice.getByRole('button', { name: /highest wins/ }).first().click()
  await expect(alice.getByRole('button', { name: 'Continue' })).toBeVisible()
  await expectToFit(alice)
  await alice.waitForTimeout(300)
  const spare = await alice.getByText(/^999,999,\d+$/).evaluateAll(numbers => numbers.map(e =>
    e.closest('li')!.getBoundingClientRect().right - e.getBoundingClientRect().right))
  expect(spare).toHaveLength(16)
  expect(Math.min(...spare), 'numbers stay inside the card').toBeGreaterThanOrEqual(0)
  const cut = await alice.getByRole('article').evaluateAll(cards => cards.map(e => e.scrollWidth - e.clientWidth))
  expect(Math.max(...cut), 'nothing sticks out of a card').toBeLessThanOrEqual(0)
  await alice.screenshot({ path: info.outputPath('reveal.png'), fullPage: true })
})

test('someone who disappears is dropped and the other player wins', async ({ browser }) => {
  const alice = await newPlayer(browser)
  const bob = await newPlayer(browser)
  await join(bob, await create(alice, 'Alice'), 'Bob')
  await alice.getByRole('button', { name: 'Start game' }).click()
  await expect(bob.getByText('Alice is picking')).toBeVisible()
  await bob.close()
  await expect(alice.getByText('Reconnecting')).toBeVisible({ timeout: 15_000 }) // a busy computer can be slow to close a tab
  await expect(alice.getByRole('heading', { name: 'You win!' })).toBeVisible({ timeout: 10_000 })
  await expect(finished(alice)).toContainText('Bob')
})

test('the host can remove players before and during a game', async ({ browser }) => {
  const alice = await newPlayer(browser)
  const bob = await newPlayer(browser)
  const carol = await newPlayer(browser)
  const invite = await create(alice, 'Alice')
  alice.on('dialog', dialog => dialog.accept())
  await join(bob, invite, 'Bob')
  await expect(bob.getByRole('button', { name: /^Remove/ })).toHaveCount(0)
  await alice.getByRole('button', { name: 'Remove Bob' }).click()
  await expect(bob.getByText('The host removed you from the lobby')).toBeVisible()

  await join(carol, invite, 'Carol')
  await alice.getByRole('button', { name: 'Start game' }).click()
  await alice.getByText('Remove a player').click()
  await alice.getByRole('button', { name: 'Remove Carol' }).click()
  await expect(carol.getByText('The host removed you from the lobby')).toBeVisible()
  await expect(alice.getByRole('heading', { name: 'You win!' })).toBeVisible()
})

test('losing the network and coming back keeps your seat', async ({ browser }) => {
  const alice = await newPlayer(browser)
  const bob = await newPlayer(browser)
  await join(bob, await create(alice, 'Alice'), 'Bob')
  await bob.context().setOffline(true)
  await expect(bob.getByText('Connection lost')).toBeVisible()
  await bob.context().setOffline(false)
  await expect(bob.getByText('Connection lost')).toBeHidden()
  await alice.getByRole('button', { name: 'Start game' }).click()
  await expect(bob.getByText('Alice is picking')).toBeVisible()
})

test('mistakes are explained', async ({ browser }) => {
  const alice = await newPlayer(browser)
  await alice.goto('/')
  await alice.getByRole('button', { name: 'Create a lobby' }).click()
  await expect(alice.getByRole('alert')).toContainText('Enter a name first')
  const invite = await create(alice, 'Alice')

  const other = await newPlayer(browser)
  await other.goto(invite)
  await other.getByLabel('Your name').fill('alice')
  await other.getByRole('button', { name: 'Join lobby' }).click()
  await expect(other.getByRole('alert')).toContainText('already using that name')
  await other.goto('/join/NOPE22')
  await other.getByLabel('Your name').fill('Bob')
  await other.getByRole('button', { name: 'Join lobby' }).click()
  await expect(other.getByRole('alert')).toContainText("doesn't exist")
})

test('the game can be played with only a keyboard', async ({ browser }) => {
  const alice = await newPlayer(browser)
  const bob = await newPlayer(browser)
  await alice.goto('/')
  await alice.keyboard.type('Alice') // the name is focused already
  await alice.keyboard.press('Enter')
  await join(bob, await alice.getByLabel('Invite link').inputValue(), 'Bob')

  const tabTo = async (name: string) => {
    const target = alice.getByRole('button', { name })
    for (let i = 0; i < 30; i++) {
      await alice.keyboard.press('Tab')
      if (await target.evaluate(e => e === document.activeElement)) return
    }
    throw new Error(`Could not tab to ${name}`)
  }
  await tabTo('Start game')
  await alice.keyboard.press('Enter')
  await expect(alice.getByText('Your turn')).toBeVisible()
  await tabTo('Magic, lowest wins')
  await alice.keyboard.press('Enter')
  await expect(alice.getByText('You picked magic, lowest wins.')).toBeVisible()
})

test('six whole cards are readable on a computer', async ({ browser }, info) => {
  const pages = [await newPlayer(browser)]
  const invite = await create(pages[0]!, 'Player 1')
  await pages[0]!.getByRole('combobox', { name: /^Players(?! can)/ }).selectOption('6')
  for (let i = 2; i <= 6; i++) {
    pages.push(await newPlayer(browser))
    await join(pages.at(-1)!, invite, `Player ${i}`)
  }
  await pages[0]!.getByRole('button', { name: 'Start game' }).click()
  await pages[0]!.getByRole('button', { name: 'Magic, highest wins' }).click()
  await expect(pages[0]!.getByRole('article')).toHaveCount(6)
  await expectToFit(pages[0]!)
  await pages[0]!.waitForTimeout(300)
  await pages[0]!.screenshot({ path: info.outputPath('reveal.png'), fullPage: true })
})

test('every screen fits a small phone with six players', async ({ browser }, info) => {
  const phone = { viewport: { width: 320, height: 640 }, deviceScaleFactor: 2 }
  const host = await newPlayer(browser, phone)
  const shot = (name: string) => host.screenshot({ path: info.outputPath(`${name}.png`), fullPage: true })
  await host.goto('/')
  await expectToFit(host)
  await shot('home')

  const invite = await create(host, 'WWWWWWWWWWWWWWW')
  await host.getByRole('combobox', { name: /^Players(?! can)/ }).selectOption('6')
  await host.getByLabel('Rounds').selectOption('10')
  const pages = [host]
  for (let i = 2; i <= 6; i++) {
    const page = await newPlayer(browser, phone)
    await join(page, invite, `Player number ${i}`)
    pages.push(page)
  }
  await expect(host.getByText('Player number 6')).toBeVisible()
  await expectToFit(host)
  await shot('lobby')

  await host.getByRole('button', { name: 'Start game' }).click()
  await expect(host.getByText('Your turn')).toBeVisible()
  await expectToFit(host)
  await shot('turn')
  await expect(host.getByRole('button', { name: 'Age, highest wins' })).toBeInViewport({ ratio: 1 })
  await host.getByRole('button', { name: 'Age, highest wins' }).click()
  await expect(host.getByText('You picked age')).toBeVisible()
  await expectToFit(host)
  await expect(host.getByRole('button', { name: 'Continue' })).toBeInViewport({ ratio: 1 })
  await shot('reveal')

  await playToTheEnd(pages)
  await expectToFit(host)
  await shot('results')
})
