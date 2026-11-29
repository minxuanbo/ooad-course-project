import { test, expect } from '@playwright/test'
import { role, permission, fixture, disabled } from './permission-actions.fixture.mjs'

/** 定义和成员读取分别受权，不因可以查看权限集合而开放其他操作。 */
test('TC-R14 角色页只读时新建、成员、编辑与启停置灰，查看权限仍可用', async ({ page }) => {
  const state = await fixture(page, ['GET /api/roles', 'GET /api/roles/{id}/permissions'])
  await page.getByRole('navigation').getByRole('link', { name: '角色与权限', exact: true }).click()
  await disabled(page.getByRole('button', { name: '新建角色', exact: true }))
  const row = page.getByRole('row').filter({ hasText: 'fixture-role' })
  for (const name of ['查看成员', '编辑', '停用']) await disabled(row.getByRole('button', { name, exact: true }))
  await page.screenshot({ path: '../.local/disabled-permission-actions-20261124/roles-readonly.png', fullPage: true })
  await row.getByRole('button', { name: '查看权限', exact: true }).click()
  await disabled(page.getByRole('dialog').getByRole('button', { name: '保存完整集合', exact: true }))
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})
