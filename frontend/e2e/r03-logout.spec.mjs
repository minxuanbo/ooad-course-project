import { test, expect } from '@playwright/test'
import { login } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

test('TC-R03 窄屏可以用键盘退出会话', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await login(page)
  await page.getByRole('button', { name: /账号菜单/ }).press('Enter')
  await page.getByRole('button', { name: '退出登录', exact: true }).focus()
  await page.keyboard.press('Enter')
  await expect(page).toHaveURL(/\/login$/)
})
