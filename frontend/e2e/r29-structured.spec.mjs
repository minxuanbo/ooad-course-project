import { test, expect } from '@playwright/test'
import { login, nav } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

test('TC-R29 日志筛选快照、续批、详情键盘和时间校验', async ({ page }) => {
  await login(page)
  await nav(page, '鉴权日志')
  await page.getByLabel('每批条数').selectOption('6')
  await expect(page.getByText('筛选条件已改变', { exact: false })).toBeVisible()
  await expect(page.getByRole('button', { name: '加载下一批' })).toBeDisabled()
  await page.getByRole('button', { name: '查询', exact: true }).click()
  await expect(page.getByText(/已加载\s+6\s+条/)).toBeVisible()
  const before = await page.locator('.audit-summary > span').first().innerText()
  await page.getByRole('button', { name: '加载下一批' }).click()
  await expect(page.getByText(/已加载\s+12\s+条/)).toBeVisible()
  expect((await page.locator('.audit-summary > span').first().innerText()).split(' · ')[0]).toBe(
    before.split(' · ')[0],
  )
  const opener = page.getByRole('button', { name: '查看详情', exact: true }).first()
  await opener.focus()
  await page.keyboard.press('Enter')
  await expect(page.getByRole('dialog')).toContainText('请求来源 IP')
  await page.keyboard.press('Escape')
  await expect(opener).toBeFocused()
  await page.getByLabel('工号', { exact: true }).fill('ui-does-not-exist')
  await page.getByRole('button', { name: '查询', exact: true }).click()
  await expect(page.getByText('没有符合条件的日志')).toBeVisible()
  await expect(page.locator('.audit-summary > span').first()).toContainText('0')
  await page.getByLabel('开始（北京时间，含）').fill('2026-11-19T10:00')
  await page.getByLabel('结束（北京时间，不含）').fill('2026-11-18T10:00')
  await page.getByRole('button', { name: '查询', exact: true }).click()
  await expect(page.getByRole('alert')).toContainText('开始时间必须早于结束时间')
})
