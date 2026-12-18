import { test, expect } from '@playwright/test'
import { fixture, submitLogin } from './login-render.fixture.mjs'

/** 失败时仅记录虚构夹具的渲染异常，便于区分接口和真实DOM故障。 */
test.afterEach(async ({ page }, info) => {
  if (info.status !== info.expectedStatus) console.log(JSON.stringify({ renderErrors: page.renderErrors }))
})

/** 工作台失败也必须显示错误与重试，不能把空白当成成功加载。 */
test('TC-R30 登录后工作台失败显示错误与重试，工作区不白屏', async ({ page }) => {
  const state = await fixture(page, { failWorkbench: true })
  await page.goto('/login')
  await submitLogin(page)
  await expect(page.getByRole('alert')).toContainText('测试工作台暂不可用')
  await expect(page.getByRole('button', { name: '重试', exact: true })).toBeVisible()
  await expect(page.locator('#page-actions .page-refresh')).toBeVisible()
  expect(state.errors).toEqual([])
})
