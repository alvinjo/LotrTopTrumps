import { expect, test, type Browser, type Page } from '@playwright/test'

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
  await expect(bob.getByText(/^\d+'\d+"$/)).toHaveCount(2)

  await alice.getByRole('button', { name: 'Continue' }).click()
  await expect(alice.getByText('Waiting for Bob')).toBeVisible()
  await expect(bob.getByRole('button', { name: 'Continue' })).toBeVisible()
  await bob.getByRole('button', { name: 'Continue' }).click()
  await expect(alice.getByText('Round 2 of 20')).toBeVisible()
  await expect(alice.getByRole('timer')).toBeVisible()
})

test('someone who disappears is dropped and the other player wins', async ({ browser }) => {
  const alice = await newPlayer(browser)
  const bob = await newPlayer(browser)
  await join(bob, await create(alice, 'Alice'), 'Bob')
  await alice.getByRole('button', { name: 'Start game' }).click()
  await expect(bob.getByText('Alice is picking')).toBeVisible()
  await bob.close()
  await expect(alice.getByText('Reconnecting')).toBeVisible()
  await expect(alice.getByRole('heading', { name: 'You win!' })).toBeVisible({ timeout: 10_000 })
  await expect(finished(alice)).toContainText('Bob')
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
