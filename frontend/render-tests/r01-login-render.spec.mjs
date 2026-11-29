import { test, expect } from '@playwright/test'
import { fixture } from './login-render.fixture.mjs'

/** 失败时仅记录虚构夹具的渲染异常，便于区分接口和真实DOM故障。 */
test.afterEach(async ({ page }, info) => {
  if (info.status !== info.expectedStatus) console.log(JSON.stringify({ renderErrors: page.renderErrors }))
})

/** 原型入口保留真实登录与密码显隐，不向正式页面带入演示账号。 */
test('TC-R01 登录页复刻原型并移除演示区域，窄屏仍可操作', async ({ page }) => {
  await page.goto('/login')
  await expect(page.getByRole('heading', { name: '欢迎登录', exact: true })).toBeVisible()
  await expect(page.locator('.login-story h1')).toContainText('管理有界，')
  await expect(page.locator('.story-illustration')).toBeVisible()
  await expect(page.getByText('试用演示账号')).toHaveCount(0)
  await expect(page.getByText('交互原型', { exact: false })).toHaveCount(0)
  const password = page.getByLabel('登录密码', { exact: true })
  await password.fill('fixture-only-password')
  await page.getByRole('button', { name: '显示密码', exact: true }).click()
  await expect(password).toHaveAttribute('type', 'text')
  await page.getByRole('button', { name: '隐藏密码', exact: true }).click()
  await expect(password).toHaveAttribute('type', 'password')
  await page.screenshot({ path: '../.local/login-prototype-20261124/login-desktop.png', fullPage: true })
  await page.setViewportSize({ width: 390, height: 844 })
  await expect(page.getByLabel('工号或手机号', { exact: true })).toBeVisible()
  await expect(password).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
  await page.screenshot({ path: '../.local/login-prototype-20261124/login-mobile.png', fullPage: true })
})
