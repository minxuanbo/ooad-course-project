import { test, expect } from '@playwright/test'
import { fixture, disabled } from './permission-actions.fixture.mjs'

/** 单一写权限不带出其他操作；保护目标继续禁用，同一操作仍能正常提交。 */
test('TC-R09 只授予停用时仅停用可用，受保护目标仍置灰', async ({ page }) => {
  const state = await fixture(page, ['GET /api/users', 'PATCH /api/users/{id}/status'])
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  const row = page.getByRole('row').filter({ hasText: 'fixture-member' })
  await disabled(row.getByRole('button', { name: '查看角色', exact: true }))
  await disabled(row.getByRole('button', { name: '调动归属', exact: true }))
  await disabled(page.getByRole('row').filter({ hasText: 'fixture-peer' }).getByRole('button', { name: '停用', exact: true }))
  await row.getByRole('button', { name: '停用', exact: true }).click()
  await page.getByRole('dialog').getByRole('button', { name: '确认停用', exact: true }).click()
  await expect(page.getByRole('dialog')).toHaveCount(0)
  await disabled(row.getByRole('button', { name: '停用', exact: true }))
  expect(state.calls.filter((call) => call.method === 'PATCH')).toHaveLength(1)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 全量部门目录可作筛选，局部管理者的调动目标仍限本人部门及下级。 */
test('TC-R09 调动目标下拉保留管理范围，筛选仍可选择其他部门', async ({ page }) => {
  const state = await fixture(page, [
    'GET /api/users', 'GET /api/departments/tree', 'PUT /api/users/{id}/department',
  ], { localScope: true })
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  await expect(page.getByLabel('部门及下级').getByRole('option', { name: '其他部门' })).toHaveCount(1)
  const row = page.getByRole('row').filter({ hasText: 'fixture-member' })
  await row.getByRole('button', { name: '调动归属', exact: true }).click()
  const target = page.getByRole('dialog').getByLabel('目标部门')
  await expect(target.getByRole('option')).toHaveCount(2)
  await expect(target.getByRole('option', { name: '测试部门', exact: true })).toHaveCount(1)
  await expect(target.getByRole('option', { name: '测试下级项目', exact: true })).toHaveCount(1)
  await expect(target.getByRole('option', { name: '其他部门', exact: true })).toHaveCount(0)
  expect(state.calls.some((call) => call.method === 'PUT')).toBe(false)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})
