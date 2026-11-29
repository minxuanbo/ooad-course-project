import { test, expect } from '@playwright/test'
import { permission, fixture, disabled } from './permission-actions.fixture.mjs'

/** 人员只读入口仍可读现有角色，但写入与受保护人员操作保留置灰。 */
test('TC-R11 人员只读按钮保留显示，角色弹窗的移除、查询和保存均置灰', async ({ page }) => {
  const state = await fixture(page, ['GET /api/users', 'GET /api/users/{id}/roles'])
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  const row = page.getByRole('row').filter({ hasText: 'fixture-member' })
  await disabled(row.getByRole('button', { name: '调动归属', exact: true }))
  await disabled(row.getByRole('button', { name: '停用', exact: true }))
  await expect(page.getByRole('dialog')).toHaveCount(0)
  await row.getByRole('button', { name: '查看角色', exact: true }).click()
  const dialog = page.getByRole('dialog')
  await disabled(dialog.getByRole('button', { name: '移除ID 7', exact: true }))
  await disabled(dialog.getByRole('button', { name: '查询', exact: true }))
  await disabled(dialog.getByRole('button', { name: '保存完整集合', exact: true }))
  await expect(dialog.locator('footer').getByRole('button', { name: '关闭', exact: true })).toBeEnabled()
  await page.screenshot({ path: '../.local/disabled-permission-actions-20261124/personnel-readonly.png', fullPage: true })
  expect(state.calls.some((call) => call.path.includes('assignable-roles'))).toBe(false)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})
