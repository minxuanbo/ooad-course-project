import { test, expect } from '@playwright/test'
import { overviewPath, fixture, submitLogin } from './login-render.fixture.mjs'

/** 失败时仅记录虚构夹具的渲染异常，便于区分接口和真实DOM故障。 */
test.afterEach(async ({ page }, info) => {
  if (info.status !== info.expectedStatus) console.log(JSON.stringify({ renderErrors: page.renderErrors }))
})

/** 本人能力仍需先返回才允许进入；延迟返回后一次挂载完整首页。 */
test('TC-R03 身份读取延迟时等待验证，返回后显示完整首页', async ({ page }) => {
  const state = await fixture(page, { holdIdentity: true })
  await page.goto('/login')
  await submitLogin(page)
  await expect(page.getByRole('button', { name: '正在验证身份…', exact: true })).toBeDisabled()
  expect(state.calls.filter((call) => call.path === overviewPath)).toHaveLength(0)
  state.releaseIdentity()
  await expect(page.locator('.overview-welcome')).toBeVisible()
  await expect(page.locator('#page-actions .page-refresh')).toBeVisible()
  expect(state.errors).toEqual([])
})
