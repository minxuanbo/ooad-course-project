import { test, expect } from '@playwright/test'
import { permission, fixture, disabled } from './permission-actions.fixture.mjs'

/** 总览分布仍可查看统计，无人员查询权限时入口置灰且悬停不变为可用色。 */
test('TC-R30 总览人员入口禁用样式不被局部规则或悬停覆盖', async ({ page }) => {
  const state = await fixture(page, ['GET /api/overview'])
  const button = page.getByRole('button', { name: /测试下级部门/ })
  await disabled(button)
  await expect(button).not.toHaveCSS('background-color', 'rgba(0, 0, 0, 0)')
  const color = await button.evaluate((element) => getComputedStyle(element).color)
  await button.hover()
  await expect(button).toHaveCSS('color', color)
  await expect(page.getByRole('dialog')).toHaveCount(0)
  await expect(page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true })).toHaveCount(0)
  expect(state.calls.some((call) => call.path === '/api/users')).toBe(false)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 部门页读取员工需要独立权限，与新增/修改/删除统一显示禁用状态。 */
test('TC-R30 部门页无权查看员工时保留灰色入口，不发人员查询', async ({ page }) => {
  const state = await fixture(page, ['GET /api/departments'])
  await page.getByRole('navigation').getByRole('link', { name: '部门管理', exact: true }).click()
  for (const name of ['查看员工', '新增下级', '修改当前部门名称', '删除当前部门'])
    await disabled(page.getByRole('button', { name, exact: true }))
  expect(state.calls.some((call) => call.path === '/api/users')).toBe(false)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 资源分类和属性维护各自检查能力，映射只读不会触发候选目录查询。 */
test('TC-R30 资源目录只读时其他分类及编辑置灰，映射可读但不能保存', async ({ page }) => {
  const state = await fixture(page, ['GET /api/permissions/tree', 'GET /api/permissions/{id}/apis'])
  await page.getByRole('navigation').getByRole('link', { name: '资源与API', exact: true }).click()
  await disabled(page.getByRole('button', { name: 'API资源', exact: true }))
  await disabled(page.getByRole('button', { name: '编辑属性', exact: true }))
  await page.getByRole('button', { name: '查看映射', exact: true }).click()
  await disabled(page.getByRole('dialog').getByRole('button', { name: '保存完整集合', exact: true }))
  expect(state.calls.some((call) => call.path === '/api/api-resources')).toBe(false)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 映射读取独立授权；无权时入口可见，但不预读或打开映射弹窗。 */
test('TC-R30 没有映射读取权限时保留置灰入口，不自动请求映射', async ({ page }) => {
  const state = await fixture(page, ['GET /api/permissions/tree'])
  await page.getByRole('navigation').getByRole('link', { name: '资源与API', exact: true }).click()
  await disabled(page.getByRole('button', { name: '查看映射', exact: true }))
  await expect(page.getByRole('dialog')).toHaveCount(0)
  expect(state.calls.some((call) => /\/permissions\/\d+\/apis$/.test(call.path))).toBe(false)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 只可读取API时保留菜单分类禁用，不会隐式请求权限树或开放API启停。 */
test('TC-R30 仅能查询API时菜单分类及启停置灰', async ({ page }) => {
  const state = await fixture(page, ['GET /api/api-resources'])
  await page.getByRole('navigation').getByRole('link', { name: '资源与API', exact: true }).click()
  await disabled(page.getByRole('button', { name: '菜单与按钮', exact: true }))
  await disabled(page.getByRole('button', { name: '启停设置', exact: true }))
  await page.screenshot({ path: '../.local/disabled-permission-actions-20261124/api-readonly.png', fullPage: true })
  expect(state.calls.some((call) => call.path === '/api/permissions/tree')).toBe(false)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 实际403仍触发能力刷新，撤销后按钮保留禁用而不是继续可提交。 */
test('TC-R30 写请求403后刷新身份，原按钮立即置灰并保留安全错误', async ({ page }) => {
  const state = await fixture(page, ['GET /api/users', 'PATCH /api/users/{id}/status'], { revokeStatus: true })
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  const row = page.getByRole('row').filter({ hasText: 'fixture-member' })
  await row.getByRole('button', { name: '停用', exact: true }).click()
  await page.getByRole('dialog').getByRole('button', { name: '确认停用', exact: true }).click()
  await expect(page.getByRole('dialog')).toContainText('测试权限已撤销')
  await disabled(page.getByRole('dialog').getByRole('button', { name: '确认停用', exact: true }))
  await page.getByRole('dialog').getByRole('button', { name: '取消', exact: true }).click()
  await disabled(row.getByRole('button', { name: '停用', exact: true }))
  expect(state.calls.filter((call) => call.method === 'PATCH')).toHaveLength(1)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})
