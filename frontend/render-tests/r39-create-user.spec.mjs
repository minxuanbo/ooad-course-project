import { test, expect } from '@playwright/test'
import { fixture } from './personnel-permissions.fixture.mjs'

const LIST_GRANTS = ['GET /api/users', 'GET /api/departments/tree']

/** 具新增权限时提交工号、姓名、部门、口令及可选字段，服务端接收归一化输入。 */
test('TC-R39 具新增权限可新增员工并重新载入列表', async ({ page }) => {
  const state = await fixture(page, [...LIST_GRANTS, 'POST /api/users'])
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  await page.getByRole('button', { name: '新增员工', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: '新增员工', exact: true })
  await expect(dialog).toBeVisible()
  await dialog.getByLabel('工号', { exact: true }).fill(' fixture-new ')
  await dialog.getByLabel('姓名', { exact: true }).fill(' 新员工 ')
  // 新增表单仅一个下拉框：所属部门。
  await dialog.locator('select').selectOption('1')
  await dialog.getByLabel('初始口令', { exact: true }).fill('init-password')
  await dialog.getByLabel('手机号（可选）', { exact: true }).fill('13800000000')
  await dialog.getByLabel('岗位（可选）', { exact: true }).fill('质检员')
  await dialog.getByRole('button', { name: '确认新增', exact: true }).click()
  await expect(page.locator('#notice')).toContainText('员工已新增')
  const created = state.created.at(-1)
  expect(created).toMatchObject({
    username: 'fixture-new', name: '新员工', departmentId: 1,
    password: 'init-password', phone: '13800000000', position: '质检员',
  })
  // 提交后重新读取人员列表。
  expect(state.calls.filter((call) => call.method === 'GET' && call.path === '/api/users').length)
    .toBeGreaterThanOrEqual(2)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 无新增权限时不显示入口，也不发起写请求。 */
test('TC-R39 缺少新增权限时不显示入口', async ({ page }) => {
  const state = await fixture(page, LIST_GRANTS)
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  await expect(page.getByRole('button', { name: '新增员工', exact: true })).toHaveCount(0)
  expect(state.calls.some((call) => call.method === 'POST' && call.path !== '/api/auth/login'))
    .toBe(false)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})
