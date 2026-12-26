import { readFileSync } from 'node:fs'
import { expect, test, type Locator, type Page } from '@playwright/test'

const sample = JSON.parse(readFileSync(new URL('../../../infra/test/fixtures/sample-edition.json', import.meta.url), 'utf8'))
const fixtureOrigin = 'https://japanese-immersion.rzxx.workers.dev'
const date = sample.date
const path = `/editions/${date}.r1.json`
const archive = { latest: date, editions: { [date]: path } }
const headers = { 'Access-Control-Allow-Origin': '*' }

test.beforeEach(async ({ page }) => {
  await page.route(`${fixtureOrigin}/archive.json`, (route) => route.fulfill({ json: archive, headers }))
  await page.route(`${fixtureOrigin}${path}`, (route) => route.fulfill({ json: sample, headers }))
})

const tutorial = (page: Page) => page.locator('[data-reader-tutorial]')
const skipTutorial = (page: Page) => tutorial(page).getByRole('button', { name: 'Skip tutorial' }).click()

async function expectWordOnly(word: Locator, neighbor: Locator, input: 'click' | 'tap') {
  // A check after release would miss a highlight that flashed during the press.
  const watch = await neighbor.evaluateHandle((node) => {
    let flashed = false
    const observer = new MutationObserver(() => { flashed = true })
    observer.observe(node, { attributeFilter: ['data-highlight'] })
    return () => {
      observer.disconnect()
      return flashed
    }
  })
  await word[input]()
  expect(await watch.evaluate((stop) => stop())).toBe(false)
  await watch.dispose()
}

async function expectHoldPreview(neighbor: Locator) {
  // The Playwright clock controls the prompt timer. CSS animations have their own timeline.
  const preview = await neighbor.evaluate((node) => {
    const [animation] = node.getAnimations()
    animation.pause()
    function colorAt(ms: number) {
      animation.currentTime = ms
      return getComputedStyle(node).backgroundColor
    }
    return { before: colorAt(179), end: colorAt(500), during: colorAt(250) }
  })
  expect(preview.before).toBe('rgba(0, 0, 0, 0)')
  // At 250ms ease-out has reached a third of the tint in either theme.
  expect(preview.during).toMatch(/^rgba\(.+, 0\.33\d*\)$/)
  expect(preview.end).toMatch(/^rgb\(/)
}

async function expectSpotlight(page: Page, target: Locator) {
  const bounds = await target.boundingBox()
  await expect.poll(() => tutorial(page).locator('[data-tutorial-spotlight]').evaluateAll((spots, box) => (
    spots.some((spot) => {
      const { left, top, right, bottom } = spot.getBoundingClientRect()
      return box && left <= box.x && top <= box.y && right >= box.x + box.width && bottom >= box.y + box.height
    })
  ), bounds)).toBe(true)
}

test('desktop lookups, authored role colors, sentence confirmation, and completion', async ({ page }) => {
  await page.goto('/')
  await expect(page.locator('header').getByRole('heading', { name: '1月1日の読みもの' })).toBeVisible()
  await expect(page.locator('header nav').locator('a, button')).toHaveCount(3)
  await skipTutorial(page)
  const sentence = page.locator('.sentence')
  const water = sentence.getByRole('button', { name: 'Look up 水', exact: true })
  const particle = sentence.getByRole('button', { name: 'Look up を' })
  const clue = page.getByRole('complementary', { name: 'Clue' })
  await water.hover()
  const hoverColor = await water.evaluate((node) => getComputedStyle(node).backgroundColor)
  const hoverBox = await water.boundingBox()
  await expectWordOnly(water, particle, 'click')
  await expect(clue.getByText('Water.', { exact: true })).toBeVisible()
  await clue.getByRole('button', { name: 'Connection' }).click()
  await expect(clue.getByText('This particle')).toHaveAttribute('data-highlight', 'gold')
  await expect(particle).toHaveAttribute('data-highlight', 'gold')
  await particle.click()
  await clue.getByRole('button', { name: 'Connection' }).click()
  await expect(clue.getByText('This particle')).toHaveAttribute('data-highlight', 'selected')
  const check = sentence.getByRole('button', { name: 'Check sentence' })
  await sentence.hover()
  await expect(check).toHaveCSS('opacity', '1')
  await check.focus()
  await page.keyboard.press('Enter')
  const confirm = clue.getByRole('button', { name: 'Show translation' })
  await expect(confirm).toBeFocused()
  const whole = await sentence.locator('[data-span-box]').evaluateAll((parts) => parts.map((part) => {
    const { top, height } = part.getBoundingClientRect()
    return { top, height, color: getComputedStyle(part).backgroundColor }
  }))
  expect(whole).toEqual(whole.map(() => ({ top: hoverBox?.y, height: hoverBox?.height, color: hoverColor })))
  await page.keyboard.press('Escape')
  await expect(confirm).toHaveCount(0)
  await expect(check).toBeFocused()
  await page.keyboard.press('Enter')
  await confirm.click()
  await expect(sentence.getByText('I drank water.')).toBeVisible()
  await expect(water).toBeVisible()
  await page.getByRole('button', { name: 'Look up 読了' }).click()
  await expect(clue.getByText('Finishing a piece of reading.')).toBeVisible()
  await page.locator('header').getByRole('link', { name: 'Reading archive' }).click()
  await expect(page).toHaveURL('/archive')
  await expect(page.getByText('Read', { exact: true })).toHaveCount(1)
  await page.locator('.archive-row').click()
  await expect(page).toHaveURL(`/read/${date}`)
  await page.getByRole('link', { name: 'Kanji of the day' }).click()
  await expect(page.getByText('Wednesday')).toBeVisible()
  await expect(page).toHaveURL(`/read/${date}/kanji`)
})

test('a mouse hold previews the sentence before the translation prompt opens', async ({ page }) => {
  await page.goto('/')
  await skipTutorial(page)
  const sentence = page.locator('.sentence')
  const selected = sentence.locator('[data-highlight="selected"]')
  await sentence.getByRole('button', { name: 'Look up 水', exact: true }).hover()
  await page.clock.install({ time: 0 })
  await page.clock.pauseAt(1000)
  await page.mouse.down()
  await expectHoldPreview(sentence.getByRole('button', { name: 'Look up を' }))
  await page.clock.fastForward(499)
  expect(await selected.count()).toBe(0)
  await page.clock.fastForward(1)
  await expect(selected).toHaveCount(4)
  await page.mouse.up()
  await expect(page.getByRole('button', { name: 'Show translation' })).toBeVisible()
})

test('moving away, scrolling or losing focus cancels the preview and prompt', async ({ page }) => {
  await page.goto('/')
  await skipTutorial(page)
  const sentence = page.locator('.sentence')
  const water = sentence.getByRole('button', { name: 'Look up 水', exact: true })
  const particle = sentence.getByRole('button', { name: 'Look up を' })
  await page.clock.install({ time: 0 })
  await page.clock.pauseAt(1000)
  for (const action of ['move', 'scroll', 'blur']) {
    await water.hover()
    await page.mouse.down()
    await page.clock.fastForward(250)
    await expectHoldPreview(particle)
    if (action === 'move') await page.mouse.move(1, 1)
    else await page.evaluate((type) => window.dispatchEvent(new Event(type)), action)
    await expect(particle).toHaveCSS('background-color', 'rgba(0, 0, 0, 0)')
    await page.clock.fastForward(300)
    await expect(page.getByRole('button', { name: 'Show translation' })).toHaveCount(0)
    await page.mouse.up()
  }
})

test('chooses a connection partner and celebrates only after every sentence is checked', async ({ page }) => {
  const edition = structuredClone(sample)
  edition.sentences.push(structuredClone(sample.sentences[0]))
  edition.sentences[0].connections.push([
    { text: 'This word', parts: [0] }, ' is connected to ', { text: 'the action', parts: [2] }, '.',
  ])
  await page.route(`${fixtureOrigin}${path}`, (route) => route.fulfill({ json: edition, headers }))
  await page.goto('/')
  await skipTutorial(page)
  const sentences = page.locator('.sentence')
  const first = sentences.first()
  const clue = page.getByRole('complementary', { name: 'Clue' })
  await first.getByRole('button', { name: 'Look up 水', exact: true }).click()
  await clue.getByRole('button', { name: 'Connection' }).click()
  await expect(clue.getByRole('button', { name: 'を', exact: true })).toBeVisible()
  await first.getByRole('button', { name: 'Look up を' }).click()
  await expect(clue.getByText('This particle')).toBeVisible()
  async function checkSentence(index: number) {
    await sentences.nth(index).hover()
    await sentences.nth(index).getByRole('button', { name: 'Check sentence' }).click()
    await clue.getByRole('button', { name: 'Show translation' }).click()
  }
  await checkSentence(0)
  await expect(page.getByRole('heading', { name: '読了おめでとう！' })).toHaveCount(0)
  const nextCheck = sentences.nth(1).getByRole('button', { name: 'Check sentence' })
  await page.mouse.move(0, 0)
  await expect(nextCheck).toHaveCSS('opacity', '0')
  const hit = await nextCheck.boundingBox()
  if (!hit) throw new Error('The next sentence checkmark is missing')
  await page.mouse.move(hit.x + hit.width / 2, hit.y + hit.height / 2)
  await expect(nextCheck).toHaveCSS('opacity', '1')
  await page.mouse.down()
  await page.mouse.up()
  await clue.getByRole('button', { name: 'Show translation' }).click()
  await expect(page.getByRole('heading', { name: '読了おめでとう！' })).toBeVisible()
  await first.getByRole('button', { name: 'I drank water.' }).click()
  await clue.getByRole('button', { name: 'Hide translation' }).click()
  await expect(first.getByRole('button', { name: 'I drank water.' })).toHaveCount(0)
  await page.locator('header').getByRole('link', { name: 'Reading archive' }).click()
  await expect(page.getByText('Read', { exact: true })).toHaveCount(1)
})

test('sync merges completed dates only after a recovery key is connected', async ({ page }) => {
  const earlier = '1999-12-31'
  const recoveryKey = '21'.repeat(32)
  const requests: string[] = []
  await page.addInitScript((date) => localStorage.setItem(`japanese-immersion:read:${date}`, 'true'), date)
  await page.route(`${fixtureOrigin}/archive.json`, (route) => route.fulfill({ json: {
    latest: date, editions: { ...archive.editions, [earlier]: `/editions/${earlier}.r1.json` },
  }, headers }))
  await page.route('**/api/progress', async (route) => {
    const request = route.request()
    requests.push(request.method())
    expect(await request.headerValue('Authorization')).toBe(`Bearer ${recoveryKey}`)
    if (request.method() === 'GET') await route.fulfill({ json: [earlier] })
    else {
      expect(request.postDataJSON()).toEqual([date])
      await route.fulfill({ status: 204 })
    }
  })
  await page.goto('/archive')
  await expect(page.getByText('Read', { exact: true })).toHaveCount(1)
  expect(requests).toEqual([])
  await page.locator(`a[href="/read/${date}"]`).click()
  await skipTutorial(page)
  await page.getByRole('button', { name: 'Settings' }).click()
  await page.getByLabel('Recovery key', { exact: true }).fill(recoveryKey)
  await page.getByRole('button', { name: 'Connect', exact: true }).click()
  await expect(page.getByText('History synced')).toBeVisible()
  expect(requests).toEqual(['GET', 'PUT'])
  await page.getByRole('button', { name: 'Close' }).click()
  await page.getByRole('link', { name: 'Reading archive' }).click()
  await expect(page.getByText('Read', { exact: true })).toHaveCount(2)
})

test('Settings and its language menu reuse the header’s Noto Sans JP fonts', async ({ page }) => {
  await page.goto('/')
  await skipTutorial(page)
  const loadedWeights = await page.evaluate(async () => {
    await document.fonts.ready
    return [...document.fonts]
      .filter((font) => font.family.includes('Noto Sans JP UI') && font.status === 'loaded')
      .map((font) => font.weight).sort()
  })
  expect(loadedWeights).toEqual(['400', '600'])

  const requests: string[] = []
  page.on('request', (request) => {
    if (request.resourceType() === 'font') requests.push(request.url())
  })
  await page.getByRole('button', { name: 'Settings' }).click()
  await page.getByRole('combobox', { name: 'Help language' }).click()
  const list = page.getByRole('listbox')
  await expect(list).toHaveCSS('font-family', /Noto Sans JP UI/)
  await page.evaluate(async () => { await document.fonts.ready })
  expect(requests).toEqual([])
})

test('Settings mounts only on activation and resets the recovery field on close', async ({ page }) => {
  await page.goto('/')
  await skipTutorial(page)
  const gear = page.getByRole('button', { name: 'Settings' })
  const kanji = page.getByRole('link', { name: 'Kanji of the day' })
  const dialog = page.getByRole('dialog')
  const panel = page.getByRole('dialog', { includeHidden: true })
  await kanji.focus()
  await gear.hover()
  await expect(panel).toHaveCount(0)
  await expect(kanji).toBeFocused()
  await page.mouse.move(0, 0)

  await page.keyboard.press('Tab')
  await expect(gear).toBeFocused()
  await expect(panel).toHaveCount(0)
  await page.keyboard.press('Enter')
  await expect(dialog).toBeFocused()
  await page.getByLabel('Recovery key', { exact: true }).fill('unfinished')
  await page.keyboard.press('Escape')
  await expect(gear).toBeFocused()
  await expect(panel).toHaveCount(0)
  await gear.click()
  await expect(page.getByLabel('Recovery key', { exact: true })).toHaveValue('')
})

test('desktop language options are usable on the first frame of a mouse press', async ({ page }) => {
  await page.goto('/')
  await skipTutorial(page)
  await page.getByRole('button', { name: 'Settings' }).click()
  const trigger = page.getByRole('combobox', { name: 'Help language' })
  await trigger.hover()
  const firstFrame = await trigger.evaluateHandle((button) => {
    const ready = new Promise<string[]>((resolve) => {
      button.addEventListener('pointerdown', () => requestAnimationFrame(() => {
        const options = document.querySelectorAll<HTMLElement>('[role="listbox"] [role="option"]')
        const usable = [...options].filter((option) => {
          const rect = option.getBoundingClientRect()
          return option.checkVisibility({ opacityProperty: true, visibilityProperty: true })
            && option.contains(document.elementFromPoint(rect.x + rect.width / 2, rect.y + rect.height / 2))
        })
        resolve(usable.map((option) => option.innerText))
      }), { once: true })
    })
    return { ready }
  })
  await page.mouse.down()
  expect(await firstFrame.evaluate(({ ready }) => ready)).toEqual(['端末の言語 (English)', 'English', 'Русский'])
  await page.mouse.up()
  const list = page.getByRole('listbox')
  // A blurred shadow stalled the first GPU raster in Helium even when the DOM was ready.
  await expect(list).toHaveCSS('box-shadow', 'none')
  await page.keyboard.press('Escape')
  await expect(list).toBeHidden()
  await expect(trigger).toBeFocused()
  await trigger.click()
  const english = page.getByRole('option', { name: 'English', exact: true })
  await english.hover()
  await expect(english).toHaveAttribute('data-highlighted', '')
  await english.click()
  await expect(list).toBeHidden()
  await expect(trigger).not.toContainText('端末の言語')
})

test('automatic help follows browser preferences until a language is saved', async ({ page }) => {
  await page.addInitScript(() => {
    Object.defineProperty(navigator, 'languages', { value: ['ja-JP', 'ru-RU', 'en'], configurable: true })
  })
  await page.goto('/')
  await tutorial(page).getByRole('button', { name: 'Пропустить обучение' }).click()
  await page.evaluate(() => {
    Object.defineProperty(navigator, 'languages', { value: ['ja-JP', 'en', 'ru-RU'] })
    window.dispatchEvent(new Event('languagechange'))
  })
  const settings = page.getByRole('button', { name: 'Settings' })
  await settings.click()
  await page.getByRole('combobox', { name: 'Help language' }).click()
  await page.getByRole('option', { name: 'English', exact: true }).click()
  await page.reload()
  await expect(settings).toBeVisible()
})

test('desktop language selection opens beside the trigger and supports the keyboard', async ({ page }) => {
  await page.goto('/')
  await skipTutorial(page)
  await page.getByRole('button', { name: 'Settings' }).click()
  const trigger = page.getByRole('combobox', { name: 'Help language' })
  await trigger.click()
  const list = page.getByRole('listbox', { name: 'Help language' })
  await expect(list).toHaveAttribute('data-presentation', 'popover')
  // The list is portalled outside Settings and cannot inherit its Japanese font stack.
  await expect(list).toHaveCSS('font-family', await trigger.evaluate((el) => getComputedStyle(el).fontFamily))
  const device = page.getByRole('option', { name: '端末の言語 (English)' })
  await expect(device).toHaveAttribute('aria-selected', 'true')
  await expect(device).toHaveAttribute('data-highlighted', '')
  await page.keyboard.press('ArrowDown')
  await expect(page.getByRole('option', { name: 'English', exact: true })).toHaveAttribute('data-highlighted', '')
  await page.keyboard.press('ArrowDown')
  const russian = page.getByRole('option', { name: 'Русский' })
  await expect(russian).toHaveAttribute('data-highlighted', '')
  await page.keyboard.press('Enter')
  const language = page.getByRole('combobox', { name: 'Язык подсказок' })
  await expect(language).toContainText('Русский')
  await language.click()
  await device.click()
  await expect(trigger).toContainText('端末の言語 (English)')
})

test('the spotlight tutorial walks through real words, connections, and sentence checking', async ({ page }) => {
  await page.goto(`/read/${date}`)
  const guide = tutorial(page)
  const sentence = page.locator('.sentence').first()
  const water = sentence.getByRole('button', { name: 'Look up 水', exact: true })
  const clue = page.getByRole('complementary', { name: 'Clue' })
  await expect(guide.getByRole('heading', { name: 'Start with a word' })).toBeVisible()
  const scrim = guide.locator('[data-tutorial-scrim]')
  await expect(scrim).toHaveCSS('pointer-events', 'auto')
  const transition = await guide.evaluateHandle((dialog) => {
    const panel = dialog.querySelector('[data-tutorial-panel]')!
    const scrim = dialog.querySelector('[data-tutorial-scrim]')!
    const state = { panel, scrim, moved: false, undimmed: false }
    panel.addEventListener('transitionrun', (event) => {
      if ((event as TransitionEvent).propertyName === 'translate') state.moved = true
    })
    const observer = new MutationObserver(() => {
      if (!scrim.isConnected || getComputedStyle(scrim).opacity !== '1') state.undimmed = true
    })
    observer.observe(document.body, { childList: true, subtree: true })
    return { state, observer }
  })
  const instruction = await guide.locator('[data-tutorial-panel]').boundingBox()
  const firstWord = await water.boundingBox()
  expect(instruction?.y).toBeGreaterThan((firstWord?.y ?? 0) + (firstWord?.height ?? 0))
  const settingsBox = await page.getByRole('button', { name: 'Settings' }).boundingBox()
  if (!settingsBox) throw new Error('The settings button is missing')
  await page.mouse.click(settingsBox.x + settingsBox.width / 2, settingsBox.y + settingsBox.height / 2)
  await expect(page.getByRole('dialog', { name: '設定' })).toHaveCount(0)
  await page.keyboard.press('Tab')
  await expect(guide.getByRole('button', { name: 'Skip tutorial' })).toBeFocused()
  await page.keyboard.press('Tab')
  await expect(water).toBeFocused()
  await page.keyboard.press('Enter')
  await expect(guide.getByRole('heading', { name: 'See how the words connect' })).toBeVisible()
  await expect.poll(() => transition.evaluate(({ state }) => state.moved)).toBe(true)
  const arrows = clue.getByRole('button', { name: 'Connection' })
  await expect(arrows).toHaveAttribute('data-tutorial-action', 'true')
  await expect(arrows).not.toHaveCSS('box-shadow', 'none')
  await arrows.click()
  await expect(guide.getByRole('heading', { name: 'Match the colors' })).toBeVisible()
  await expect(guide.locator('[data-tutorial-spotlight]')).toHaveCount(2)
  expect(await transition.evaluate(({ state, observer }) => {
    observer.disconnect()
    return !state.undimmed && state.panel.isConnected && state.scrim.isConnected
  })).toBe(true)
  await guide.getByRole('button', { name: 'Continue' }).click()
  const explore = guide.getByRole('heading', { name: 'Explore at your own pace' })
  await expect(explore).toBeVisible()
  await expect(scrim).toHaveCSS('pointer-events', 'auto')
  await expect(scrim).toHaveCSS('opacity', '1')
  const check = sentence.getByRole('button', { name: 'Check sentence' })
  const text = sentence.locator('[data-passage-text]')
  await expect(check).toHaveCSS('opacity', '1')
  await expect(check).toHaveAttribute('data-tutorial-action', 'true')
  await expect(check).not.toHaveCSS('box-shadow', 'none')
  await expectSpotlight(page, text)
  await expectSpotlight(page, check)
  await expectSpotlight(page, clue.locator('[data-tutorial-clue]'))
  const textBox = await text.boundingBox()
  const checkBox = await check.boundingBox()
  if (!textBox || !checkBox) throw new Error('The sentence or checkmark is missing')
  const space = { x: (textBox.x + textBox.width + checkBox.x) / 2, y: checkBox.y + checkBox.height / 2 }
  const isDimmed = (point = space) => page.evaluate(({ x, y }) => document.elementFromPoint(x, y)?.hasAttribute('data-tutorial-scrim'), point)
  const clueClearance = () => guide.locator('[data-tutorial-spotlight]').evaluateAll((spots) => {
    const boxes = spots.map((spot) => spot.getBoundingClientRect()).sort((a, b) => a.x - b.x)
    return boxes.length === 3 ? boxes[2].left - boxes[1].right : 0
  })
  const hasCircularBuffer = () => page.evaluate(({ x, y, width, height }) => {
    const dimmed = (radius: number, angle: number) => document.elementFromPoint(
      x + width / 2 + radius * Math.cos(angle), y + height / 2 + radius * Math.sin(angle),
    )?.hasAttribute('data-tutorial-scrim')
    const edge = width / 2 + 12
    return Array.from({ length: 8 }, (_, index) => index * Math.PI / 4)
      .every((angle) => !dimmed(edge - 1, angle) && dimmed(edge + 1, angle))
  }, checkBox)
  expect(await isDimmed()).toBe(true)
  await expect.poll(clueClearance).toBeGreaterThanOrEqual(10)
  await expect.poll(hasCircularBuffer).toBe(true)
  await expect(clue.getByText('This particle')).toBeVisible()
  await sentence.getByRole('button', { name: 'Look up を' }).click()
  await expect(clue.getByText('Direct object marker.')).toBeVisible()
  await expect(explore).toBeVisible()
  await page.reload()
  await expect(explore).toBeVisible()
  await check.click()
  await expect(guide.getByRole('heading', { name: 'Reveal the translation' })).toBeVisible()
  await expectSpotlight(page, text)
  await expect.poll(() => isDimmed({ x: checkBox.x + checkBox.width / 2, y: checkBox.y + checkBox.height / 2 })).toBe(true)
  await expect(check).not.toHaveAttribute('data-tutorial-check')
  await expect(check).not.toHaveAttribute('data-tutorial-action')
  const translate = clue.getByRole('button', { name: 'Show translation' })
  await expect(translate).toHaveAttribute('data-tutorial-action', 'true')
  await expect(translate).not.toHaveCSS('box-shadow', 'none')
  await water.click()
  await expect(explore).toBeVisible()
  await expect(arrows).toBeVisible()
  await check.click()
  await expect(translate).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(explore).toBeVisible()
  await check.click()
  await expect(guide.getByRole('heading', { name: 'Reveal the translation' })).toBeVisible()
  await translate.click()
  await expect(guide.getByRole('heading', { name: 'Read beyond the passage' })).toBeVisible()
  await page.getByRole('button', { name: 'Look up 読了' }).click()
  await expect(guide).toHaveCount(0)
  await page.reload()
  await expect(water).toBeVisible()
  await expect(guide).toHaveCount(0)
  await page.getByRole('button', { name: 'Settings' }).click()
  await page.getByRole('button', { name: 'Replay the reading tutorial' }).click()
  await expect(guide.getByRole('heading', { name: 'Start with a word' })).toBeVisible()
})

test('replay keeps the passage in place and teaches connections after an unrelated lookup', async ({ page }) => {
  const edition = structuredClone(sample)
  edition.sentences[0].parts.splice(-1, 0, { text: 'よ', lookup: { meaning: 'Emphasis.' } })
  edition.sentences.push(structuredClone(sample.sentences[0]), structuredClone(sample.sentences[0]))
  await page.route(`${fixtureOrigin}${path}`, (route) => route.fulfill({ json: edition, headers }))
  await page.addInitScript((date) => {
    localStorage.setItem('japanese-immersion:reader-tutorial', JSON.stringify({ skipped: true }))
    sessionStorage.setItem(`japanese-immersion:sentences:${date}:1`, '[0,1]')
  }, date)
  await page.goto(`/read/${date}`)
  const guide = tutorial(page)
  const sentences = page.locator('.sentence')
  const first = sentences.nth(0)
  const second = sentences.nth(1)
  const third = sentences.nth(2)
  const unrelated = first.getByRole('button', { name: 'Look up よ' })
  const water = first.getByRole('button', { name: 'Look up 水', exact: true })
  const clue = page.getByRole('complementary', { name: 'Clue' })
  const spots = guide.locator('[data-tutorial-spotlight]')
  const explore = guide.getByRole('heading', { name: 'Explore at your own pace' })
  await expect(first.getByText('I drank water.')).toBeVisible()
  const normalTop = (await first.boundingBox())?.y
  await page.getByRole('button', { name: 'Settings' }).click()
  await page.getByRole('button', { name: 'Replay the reading tutorial' }).click()
  await expect(guide.getByRole('heading', { name: 'Start with a word' })).toBeVisible()
  await expect(first.getByText('I drank water.')).toHaveCount(0)
  await expect(second.getByText('I drank water.')).toBeVisible()
  expect((await first.boundingBox())?.y).toBe(normalTop)
  const tops = () => sentences.evaluateAll((rows) => rows.map((row) => row.getBoundingClientRect().top))
  const originalTops = await tops()
  const firstText = first.locator('[data-passage-text]')
  const expectPassageSpot = async (check?: Locator) => {
    await expect(spots).toHaveCount(check ? 3 : 2)
    await expectSpotlight(page, firstText)
    if (check) await expectSpotlight(page, check)
    expect(await tops()).toEqual(originalTops)
  }

  await unrelated.click()
  await expect(guide.getByRole('heading', { name: 'Read the clue' })).toBeVisible()
  await expect(clue.getByText('Emphasis.')).toBeVisible()
  await expectPassageSpot()
  await guide.getByRole('button', { name: 'Continue' }).click()
  await expect(guide.getByRole('heading', { name: 'Try a connected word' })).toBeVisible()
  await expectPassageSpot()
  await expect(water).toHaveAttribute('data-highlight', 'gold')
  await unrelated.click()
  await expect(guide.getByRole('heading', { name: 'Try a connected word' })).toBeVisible()
  await water.click()
  await expect(guide.getByRole('heading', { name: 'See how the words connect' })).toBeVisible()
  await clue.getByRole('button', { name: 'Connection' }).click()
  await expect(guide.getByRole('heading', { name: 'Match the colors' })).toBeVisible()
  await expectPassageSpot()
  await guide.getByRole('button', { name: 'Continue' }).click()
  await expect(explore).toBeVisible()
  const firstCheck = first.getByRole('button', { name: 'Check sentence' })
  await expectPassageSpot(firstCheck)
  const outside = await third.getByRole('button', { name: 'Look up を' }).boundingBox()
  if (!outside) throw new Error('The next sentence is missing')
  await page.mouse.click(outside.x + outside.width / 2, outside.y + outside.height / 2)
  await expect(clue.getByText('This particle')).toBeVisible()
  await first.getByRole('button', { name: 'Look up を' }).click()
  await expect(clue.getByText('Direct object marker.')).toBeVisible()
  await expectPassageSpot(firstCheck)
  await expect(firstCheck).toHaveCSS('opacity', '1')
  await firstCheck.click()
  await expect(guide.getByRole('heading', { name: 'Reveal the translation' })).toBeVisible()
  await expectPassageSpot()
  await clue.getByRole('button', { name: 'Show translation' }).click()
  await expect(first.getByText('I drank water.')).toBeVisible()
})

test.describe('touch', () => {
  test.use({ hasTouch: true, isMobile: true, viewport: { width: 375, height: 720 } })

  async function press(page: Page, points: { x: number; y: number }[], hold?: number | (() => Promise<void>)) {
    const client = await page.context().newCDPSession(page)
    await client.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [points[0]] })
    if (typeof hold === 'number') await page.waitForTimeout(hold)
    else await hold?.()
    for (const point of points.slice(1)) {
      await client.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [point] })
    }
    await client.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] })
    await client.detach()
  }

  test('releasing a touch during the fade opens just the word', async ({ page }) => {
    await page.goto('/')
    await skipTutorial(page)
    const sentence = page.locator('.sentence')
    const water = sentence.getByRole('button', { name: 'Look up 水', exact: true })
    const particle = sentence.getByRole('button', { name: 'Look up を' })
    const box = await water.boundingBox()
    if (!box) throw new Error('Sentence word is missing')
    await page.clock.install({ time: 0 })
    await page.clock.pauseAt(1000)
    await press(page, [{ x: box.x + box.width / 2, y: box.y + box.height / 2 }], async () => {
      await page.clock.fastForward(250)
      await expectHoldPreview(particle)
    })
    await page.clock.fastForward(500)
    await expect(page.getByRole('dialog').getByText('Water.', { exact: true })).toBeVisible()
    await expect(particle).toHaveCSS('background-color', 'rgba(0, 0, 0, 0)')
  })

  test('keeps words tappable over the clue sheet and confirms a hold without taking line width', async ({ page }) => {
    await page.goto(`/read/${date}`)
    await skipTutorial(page)
    const sentence = page.locator('.sentence')
    const water = sentence.getByRole('button', { name: 'Look up 水', exact: true })
    const particle = sentence.getByRole('button', { name: 'Look up を' })
    const sheet = page.getByRole('dialog')
    await expect(water).toBeVisible()
    const width = (await sentence.boundingBox())?.width
    await expectWordOnly(water, particle, 'tap')
    await expect(sheet.getByText('Water.', { exact: true })).toBeVisible()
    await particle.tap()
    await expect(sheet.getByText('Direct object marker.')).toBeVisible()
    await expect(sheet.getByRole('button', { name: 'Check sentence' })).toHaveCount(0)
    await expect(sheet).toHaveCSS('translate', '0px')
    const grip = await page.locator('.drawer-grip').boundingBox()
    if (!grip) throw new Error('Sheet is missing its drag handle')
    const gripX = grip.x + grip.width / 2
    const gripY = grip.y + grip.height / 2
    await press(page, [0, 30, 65, 110, 150, 190, 225].map((dy) => ({ x: gripX, y: Math.min(gripY + dy, 716) })))
    await expect(sheet).toBeHidden()
    const word = await particle.boundingBox()
    if (!word) throw new Error('Sentence word is missing')
    await press(page, [{ x: word.x + word.width / 2, y: word.y + word.height / 2 }], 620)
    await expect(sheet.getByRole('button', { name: 'Show translation' })).toBeVisible()
    await expect(sentence.locator('[data-span-box]:not([data-highlight="selected"])')).toHaveCount(0)
    await sheet.getByRole('button', { name: 'Show translation' }).tap()
    await expect(sentence.getByText('I drank water.')).toBeVisible()
    expect((await sentence.boundingBox())?.width).toBe(width)
    await page.getByRole('button', { name: 'Settings' }).tap()
    await page.getByRole('combobox', { name: 'Help language' }).tap()
    await expect(page.getByRole('listbox', { name: 'Help language' })).toHaveAttribute('data-presentation', 'sheet')
    await page.getByRole('option', { name: 'Русский' }).tap()
    await page.getByRole('button', { name: 'Закрыть' }).tap()
    await expect(sentence.getByText('Я выпил воду.')).toBeVisible()
  })

  test('the touch tutorial spotlights the clue sheet and teaches the hold gesture', async ({ page }) => {
    await page.goto('/')
    const guide = tutorial(page)
    const clue = page.locator('[data-slot="drawer-content"]')
    await expect(guide.getByRole('heading', { name: 'Start with a word' })).toBeVisible()
    const water = page.getByRole('button', { name: 'Look up 水', exact: true })
    const sentence = page.locator('.sentence')
    const originalTop = (await sentence.boundingBox())?.y
    await water.tap()
    await expect(guide.getByRole('heading', { name: 'See how the words connect' })).toBeVisible()
    await clue.getByRole('button', { name: 'Connection' }).tap()
    await expect(guide.getByRole('heading', { name: 'Match the colors' })).toBeVisible()
    await expect(guide.locator('[data-tutorial-spotlight]')).toHaveCount(2)
    await guide.getByRole('button', { name: 'Continue' }).tap()
    await expect(guide.getByText('press and hold it.', { exact: false })).toBeVisible()
    await page.getByRole('button', { name: 'Look up を' }).tap()
    await expect(clue.getByText('Direct object marker.')).toBeVisible()
    await expect(guide.getByRole('heading', { name: 'Explore at your own pace' })).toBeVisible()
    await expectSpotlight(page, sentence)
    await expectSpotlight(page, clue.locator('[data-tutorial-clue]'))
    await expect(sentence.getByRole('button', { name: 'Check sentence' })).toHaveCSS('opacity', '0')
    await clue.getByRole('button', { name: 'Connection' }).tap()
    await expect(clue.getByText('This particle')).toBeVisible()
    expect((await sentence.boundingBox())?.y).toBe(originalTop)
    const row = await sentence.boundingBox()
    if (!row) throw new Error('The highlighted sentence is missing')
    await press(page, [{ x: row.x + row.width - 12, y: row.y + row.height / 2 }], 620)
    await expect(guide.getByRole('heading', { name: 'Reveal the translation' })).toBeVisible()
    await expect(guide.locator('[data-tutorial-spotlight]')).toHaveCount(2)
    expect((await sentence.boundingBox())?.y).toBe(originalTop)
    await clue.getByRole('button', { name: 'Show translation' }).tap()
    await expect(page.getByText('I drank water.', { exact: true })).toBeVisible()
  })
})
