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
  await expect(dialog.getByRole('button', { name: '新增并分配角色', exact: true })).toHaveCount(0)
  await dialog.getByRole('button', { name: '确认新增', exact: true }).click()
  await expect(page.locator('#notice')).toContainText('员工已新增')
  const created = state.created.at(-1)
  expect(created).toMatchObject({
    username: 'fixture-new', name: '新员工', departmentId: 1,
    password: 'init-password', phone: '13800000000', position: '质检员',
  })
  await expect(page.getByRole('columnheader', { name: '电话号码', exact: true })).toBeVisible()
  await expect(page.getByRole('row').filter({ hasText: 'outside-member' })).toContainText('13900000123')
  await expect(page.getByRole('row').filter({ hasText: 'fixture-member' })).toContainText('未提供')
  await expect(page.getByRole('row').filter({ hasText: 'fixture-new' })).toContainText('13800000000')
  // 提交后重新读取人员列表。
  expect(state.calls.filter((call) => call.method === 'GET' && call.path === '/api/users').length)
    .toBeGreaterThanOrEqual(2)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

const ASSIGN_GRANTS = [
  ...LIST_GRANTS, 'POST /api/users', 'GET /api/users/{id}/roles',
  'GET /api/users/{id}/assignable-roles', 'PUT /api/users/{id}/roles',
]

/** 选择继续分配的操作者在刚创建的员工上使用现有角色接口。 */
for (const finish of ['保存', '跳过']) {
  test(`TC-R39 新增后可直接分配初始角色并${finish}`, async ({ page }) => {
    const state = await fixture(page, ASSIGN_GRANTS)
    await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
    await page.getByRole('button', { name: '新增员工', exact: true }).click()
    const form = page.getByRole('dialog', { name: '新增员工', exact: true })
    await form.getByLabel('工号', { exact: true }).fill('fixture-role-step')
    await form.getByLabel('姓名', { exact: true }).fill('角色实验员工')
    await form.getByLabel('初始口令', { exact: true }).fill('fixture-initial-password')
    await form.getByRole('button', { name: '新增并分配角色', exact: true }).click()
    const editor = page.getByRole('dialog', { name: '角色实验员工 · 分配初始角色', exact: true })
    await expect(editor.getByRole('checkbox', { name: /实验初始角色/ })).toBeVisible()
    if (finish === '保存') {
      await editor.getByRole('checkbox', { name: /实验初始角色/ }).check()
      await editor.getByRole('button', { name: '保存完整集合', exact: true }).click()
      await editor.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
      await expect(page.getByRole('row').filter({ hasText: 'fixture-role-step' }))
        .toContainText('实验初始角色')
      expect(state.roleWrites).toEqual([{ ids: [7], expectedIds: [] }])
    } else {
      await editor.getByRole('button', { name: '跳过分配', exact: true }).click()
      await expect(page.getByRole('row').filter({ hasText: 'fixture-role-step' }))
        .toContainText('未授予角色')
      expect(state.roleWrites).toEqual([])
    }
    await expect(editor).toBeHidden()
    expect(state.created).toHaveLength(1)
    expect(state.denied).toEqual([])
    expect(state.errors).toEqual([])
  })
}

/** 一级账号虽能新增员工，仍不能接续修改同级人员角色。 */
test('TC-R39 一级操作者即使具有角色路由也只显示直接新增', async ({ page }) => {
  await fixture(page, ASSIGN_GRANTS, { managementLevel: 1 })
  await page.getByRole('link', { name: '人员管理', exact: true }).click()
  await page.getByRole('button', { name: '新增员工', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: '新增员工', exact: true })
  await expect(dialog.getByRole('button', { name: '确认新增', exact: true })).toBeVisible()
  await expect(dialog.getByRole('button', { name: '新增并分配角色', exact: true })).toHaveCount(0)
})

/** 初始分配遇到旧草稿时，主动重读后才能继续保存。 */
test('TC-R39 角色并发变更时提示重新读取最新角色', async ({ page }) => {
  const state = await fixture(page, ASSIGN_GRANTS, { roleConflict: true })
  await page.getByRole('link', { name: '人员管理', exact: true }).click()
  await page.getByRole('button', { name: '新增员工', exact: true }).click()
  const form = page.getByRole('dialog', { name: '新增员工', exact: true })
  await form.getByLabel('工号', { exact: true }).fill('fixture-role-conflict')
  await form.getByLabel('姓名', { exact: true }).fill('角色冲突员工')
  await form.getByLabel('初始口令', { exact: true }).fill('fixture-initial-password')
  await form.getByRole('button', { name: '新增并分配角色', exact: true }).click()

  const editor = page.getByRole('dialog', { name: '角色冲突员工 · 分配初始角色', exact: true })
  await editor.getByRole('checkbox', { name: /实验初始角色/ }).check()
  await editor.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await editor.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
  await expect(editor.getByRole('alert')).toContainText('角色已被其他操作修改')
  await expect(editor.getByRole('button', { name: '确认保存完整集合', exact: true })).toBeHidden()
  await editor.getByRole('button', { name: '重新读取角色', exact: true }).click()
  await expect(editor.getByRole('checkbox', { name: /实验初始角色/ })).toBeChecked()
  await editor.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await editor.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
  await expect(editor).toBeHidden()
  expect(state.roleWrites).toEqual([{ ids: [7], expectedIds: [] }, { ids: [7], expectedIds: [7] }])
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

/** 字符少于 72 但 UTF-8 超限的口令不提交，边界内可继续填写。 */
test('TC-R39 初始口令按 UTF-8 字节校验', async ({ page }) => {
  const state = await fixture(page, ['GET /api/users', 'GET /api/departments/tree', 'POST /api/users'])
  await page.getByRole('link', { name: '人员管理', exact: true }).click()
  await page.getByRole('button', { name: '新增员工', exact: true }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('工号', { exact: true }).fill('r39-byte-limit')
  await dialog.getByLabel('姓名', { exact: true }).fill('测试口令')
  const submit = dialog.getByRole('button', { name: '确认新增', exact: true })
  const password = dialog.getByLabel('初始口令', { exact: true })
  for (const value of ['a'.repeat(73), '密'.repeat(25)]) {
    await password.fill(value)
    await expect(password).toHaveValue(value)
    await expect(dialog.getByRole('alert')).toContainText('72 个 UTF-8 字节')
    await expect(submit).toBeDisabled()
  }
  expect(state.created).toEqual([])
  await password.fill('密'.repeat(24))
  await expect(submit).toBeEnabled()
})
