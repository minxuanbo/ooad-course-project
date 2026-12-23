import { test, expect } from '@playwright/test'
import { expectCenteredDialog, preview } from './prototype-alignment.fixture.mjs'

test('TC-R34 有详情权限时按日志 ID 回读来源 IP 和北京时间', async ({ page }) => {
  const { requests } = await preview(page)
  await page.goto('/logs')
  await page.getByRole('button', { name: '查看详情', exact: true }).first().click()
  const dialog = page.getByRole('dialog')
  await expectCenteredDialog(page, dialog)
  await expect(dialog).toContainText('请求来源 IP')
  await expect(dialog).toContainText('192.0.2.24')
  await expect(dialog).toContainText('时间（北京时间）')
  expect(requests.filter(({ path }) => /^\/authorization-logs\/\d+$/.test(path))).toHaveLength(1)
})

test('TC-R34 仅有日志列表权限时能看列表但隐藏详情入口', async ({ page }) => {
  const { requests } = await preview(page, ['GET /api/authorization-logs'])
  await page.goto('/logs')
  await expect(page.locator('tbody tr').first()).toBeVisible()
  await expect(page.getByRole('button', { name: '查看详情', exact: true })).toHaveCount(0)
  expect(requests.some(({ path }) => path.startsWith('/authorization-logs/'))).toBe(false)
})
