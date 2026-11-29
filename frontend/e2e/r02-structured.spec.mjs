import { test, expect } from '@playwright/test'
import { password, login } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

test('TC-R02 窄屏登录失败重试、键盘提交', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await page.goto('/login')
  await page.getByLabel('工号或手机号', { exact: true }).focus()
  await page.keyboard.type('ui-admin')
  await page.keyboard.press('Tab')
  await expect(page.getByLabel('登录密码', { exact: true })).toBeFocused()
  await page.keyboard.type('incorrect-fixture-password')
  await page.keyboard.press('Enter')
  await expect(page.getByRole('alert')).not.toBeEmpty()
  await expect(page.getByLabel('工号或手机号', { exact: true })).toHaveValue('ui-admin')
  await page.getByLabel('登录密码', { exact: true }).fill(password)
  await page.keyboard.press('Tab')
  await expect(page.getByRole('button', { name: '显示密码', exact: true })).toBeFocused()
  await page.keyboard.press('Tab')
  await page.keyboard.press('Enter')
  await expect(page.getByRole('navigation')).toBeVisible()
})
