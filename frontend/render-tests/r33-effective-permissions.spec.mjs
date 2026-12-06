import { test, expect } from '@playwright/test'
import { fixture } from './personnel-permissions.fixture.mjs'

const BASE_GRANTS = ['GET /api/users', 'GET /api/departments/tree']

/** 本人可查看自己的有效权限，按应用分组并显示来源角色与应用启停。 */
test('TC-R33 本人有效权限按应用分组并显示来源角色状态', async ({ page }) => {
  const state = await fixture(page, BASE_GRANTS)
  await page.getByRole('button', { name: '我的权限', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: '我的有效权限', exact: true })
  await expect(dialog).toBeVisible()
  await expect(dialog).toContainText('权限管理系统')
  await expect(dialog).toContainText('登录RBAC')
  await expect(dialog).toContainText('测试角色')
  await expect(dialog).toContainText('课程系统')
  // 停用应用与停用来源角色分别标注停用。
  await expect(dialog.getByText('停用', { exact: false }).first()).toBeVisible()
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 具读取权时可查看指定人员的有效权限及来源。 */
test('TC-R33 查看人员有效权限显示来源角色', async ({ page }) => {
  const state = await fixture(page, [...BASE_GRANTS, 'GET /api/users/{id}/permissions'])
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  const row = page.getByRole('row').filter({ hasText: 'fixture-member' })
  await row.getByRole('button', { name: '有效权限', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: '测试下级 · 有效权限', exact: true })
  await expect(dialog).toBeVisible()
  await expect(dialog).toContainText('查询人员')
  await expect(dialog).toContainText('测试角色')
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 缺读取权时按钮禁用，原生点击也不发起人员权限请求。 */
test('TC-R33 缺少读取权时有效权限入口禁用', async ({ page }) => {
  const state = await fixture(page, BASE_GRANTS)
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  const row = page.getByRole('row').filter({ hasText: 'fixture-member' })
  const button = row.getByRole('button', { name: '有效权限', exact: true })
  await expect(button).toBeDisabled()
  await button.evaluate((element) => element.click())
  await expect(page.getByRole('dialog')).toHaveCount(0)
  expect(state.calls.some((call) => /\/users\/\d+\/permissions$/.test(call.path))).toBe(false)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 无有效权限返回空提示，读取失败给出明确提示并可重试。 */
test('TC-R33 区分无有效权限与读取失败', async ({ page }) => {
  const empty = await fixture(page, [...BASE_GRANTS, 'GET /api/users/{id}/permissions'], {
    targetPermissionItems: [],
  })
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  await page.getByRole('row').filter({ hasText: 'fixture-member' })
    .getByRole('button', { name: '有效权限', exact: true }).click()
  await expect(page.getByRole('dialog')).toContainText('当前没有任何有效权限。')
  expect(empty.denied).toEqual([])
})

test('TC-R33 读取失败显示无权限提示并可重试', async ({ page }) => {
  const denied = await fixture(page, [...BASE_GRANTS, 'GET /api/users/{id}/permissions'], {
    permissionStatus: 403,
  })
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  await page.getByRole('row').filter({ hasText: 'fixture-member' })
    .getByRole('button', { name: '有效权限', exact: true }).click()
  const dialog = page.getByRole('dialog')
  await expect(dialog).toContainText('当前没有查看该人员有效权限的权限。')
  await expect(dialog.getByRole('button', { name: '重试', exact: true })).toBeVisible()
  expect(denied.errors).toEqual([])
})
