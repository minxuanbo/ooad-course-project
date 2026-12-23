import { test, expect } from '@playwright/test'
import { setup } from './applications.fixture.mjs'

/** 登录本身不授予任何业务菜单，也不查询其业务数据。 */
test('TC-R02 只授登录显示个人工作台，不显示业务菜单或查询业务数据', async ({ page }) => {
  const state = await setup(page, 'login')
  await expect(page.getByRole('navigation').getByRole('link', { name: '授权约束', exact: true })).toHaveCount(0)
  await expect(page.getByRole('navigation').getByRole('link', { name: '应用管理', exact: true })).toHaveCount(0)
  expect(state.calls.every((call) => call === 'POST /api/auth/login' || call === 'GET /api/me' || call === 'GET /api/me/workbench')).toBe(true)
  expect(state.errors).toEqual([])
})
