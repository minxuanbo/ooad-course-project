import { test, expect } from '@playwright/test'
import { identityPath, workbenchPath, fixture, submitLogin } from './login-render.fixture.mjs'

/** 失败时仅记录虚构夹具的渲染异常，便于区分接口和真实DOM故障。 */
test.afterEach(async ({ page }, info) => {
  if (info.status !== info.expectedStatus) console.log(JSON.stringify({ renderErrors: page.renderErrors }))
})

/** 首次登录无需刷新就显示工作台、右上操作及下一菜单，退出重登亦保持完整页面。 */
test('TC-R04 登录与退出重登直接显示首页数据及下一菜单，无需刷新', async ({ page }) => {
  const state = await fixture(page)
  await page.goto('/login')
  for (let attempt = 0; attempt < 2; attempt++) {
    await submitLogin(page)
    await expect(page.locator('.welcome')).toBeVisible()
    await expect(page.getByText('当前系统', { exact: true })).toBeVisible()
    await expect(page.locator('#page-actions .page-refresh')).toBeVisible()
    await page.getByRole('navigation').getByRole('link', { name: '部门管理', exact: true }).click()
    await expect(page.getByRole('heading', { name: '部门管理', level: 1, exact: true })).toBeVisible()
    await expect(page.locator('#page-actions .page-refresh')).toBeVisible()
    await page.getByRole('button', { name: /账号菜单/ }).press('Enter')
    await page.getByRole('button', { name: '退出登录', exact: true }).click()
    await expect(page.getByRole('button', { name: '登录', exact: true })).toBeVisible()
  }
  expect(state.calls.filter((call) => call.path === workbenchPath)).toHaveLength(2)
  expect(state.errors).toEqual([])
})

/** 打开遗留失效会话时只自动读取一次身份；回到登录后不继续请求业务数据。 */
test('TC-R04 失效会话自动回登录且不重复请求，重新登录后直接显示首页', async ({ page }) => {
  const state = await fixture(page)
  await page.addInitScript(() => sessionStorage.setItem('rbacToken', 'expired-render-fixture'))
  await page.goto('/')
  await expect(page.getByRole('button', { name: '登录', exact: true })).toBeVisible()
  await expect(page.locator('#notice')).toContainText('测试身份失效')
  expect(state.calls.map((call) => call.path)).toEqual([identityPath])
  expect(await page.evaluate(() => sessionStorage.getItem('rbacToken'))).toBeNull()
  await submitLogin(page)
  await expect(page.locator('.welcome')).toBeVisible()
  await expect(page.locator('#page-actions .page-refresh')).toBeVisible()
  expect(state.errors).toEqual([])
})
