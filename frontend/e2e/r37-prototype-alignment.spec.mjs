import { test, expect } from '@playwright/test'
import { preview } from './prototype-alignment.fixture.mjs'

test('TC-R37 鉴权日志不把HTTP200无权限查询误标为请求拒绝', async ({ page }) => {
  await preview(page, null, { eventType: 'PERMISSION_CHECK', allowed: false, httpStatus: 200 })
  await page.goto('/')
  await expect(page.locator('.overview-activity')).toHaveCount(0)
  await page.goto('/logs')
  await expect(page.locator('tbody tr').first()).toContainText('无权限')
})
