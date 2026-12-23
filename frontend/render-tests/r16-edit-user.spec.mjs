import { test, expect } from '@playwright/test'
import { fixture, hidden } from './permission-actions.fixture.mjs'

const LIST = 'GET /api/users'
const EDIT = 'PUT /api/users/{id}/profile'
const TARGET = '**/api/users/2/profile'

/** 仅控制本场景的资料提交响应。人员列表沿用共享夹具，保存成功后才能读到新资料。 */
async function personnel(page, { grants = [LIST, EDIT], beforeSave } = {}) {
  const state = await fixture(page, grants, { localScope: true })
  const employee = state.people.find(person => person.id === 2)
  Object.assign(employee, { phone: '13800000000', position: '质检员' })
  const writes = []
  if (grants.includes(EDIT)) {
    await page.route(TARGET, async route => {
      const request = route.request()
      expect(request.method()).toBe('PUT')
      expect(request.headers().authorization).toBe('Bearer permission-render-fixture')
      const profile = request.postDataJSON()
      writes.push(profile)
      const failure = await beforeSave?.(writes.length)
      if (failure) {
        await route.fulfill(failure)
        return
      }
      Object.assign(employee, profile)
      await route.fulfill({ status: 204 })
    })
  }
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  const row = page.getByRole('row', { includeHidden: true }).filter({ hasText: employee.username })
  await expect(row).toContainText(employee.phone)
  const dialog = page.getByRole('dialog', { name: '编辑员工', exact: true })
  return {
    state, writes, row, dialog,
    edit: row.getByRole('button', { name: '编辑', exact: true }),
    save: dialog.getByRole('button', { name: '保存', exact: true }),
    name: dialog.getByLabel('姓名', { exact: true }),
    phone: dialog.getByLabel('手机号（可选）', { exact: true }),
    position: dialog.getByLabel('岗位（可选）', { exact: true }),
  }
}

/** 仅有人员读取权或其他人员写权限都不代表拥有编辑权。 */
test('TC-R16 缺少资料编辑权限时可查看人员，但看不到编辑按钮', async ({ page }) => {
  const { state, edit } = await personnel(page, { grants: [LIST, 'PATCH /api/users/{id}/status'] })
  await hidden(edit)
  await expect(page.getByRole('button', { name: '停用', exact: true })).toBeVisible()
  expect(state.calls.some(call => call.method === 'PUT')).toBe(false)
  expect(state.denied).toEqual([])
})

/** 取消不能提前写表格，也不能把未保存的改动带到下一次打开。 */
test('TC-R16 按行限制编辑，回填资料并禁止修改工号和提交空白姓名', async ({ page }) => {
  const { edit, dialog, row, name, phone, position, save, writes } = await personnel(page)
  const outside = page.getByRole('row').filter({ hasText: 'fixture-outside' })
  await expect(outside).toBeVisible()
  await hidden(outside.getByRole('button', { name: '编辑', exact: true }))
  await edit.click()
  const username = dialog.getByLabel('工号', { exact: true })
  await expect(username).toHaveValue('fixture-member')
  await expect(username).not.toBeEditable()
  await expect(name).toHaveValue('测试下级')
  await expect(phone).toHaveValue('13800000000')
  await expect(position).toHaveValue('质检员')
  for (const [field, limit] of [[name, 100], [phone, 32], [position, 191]]) {
    await expect(field).toHaveAttribute('maxlength', String(limit))
  }
  await name.fill('   ')
  await expect(save).toBeDisabled()
  await phone.fill('13900000000')
  await dialog.getByRole('button', { name: '取消', exact: true }).click()
  await expect(row).toContainText('13800000000')
  await edit.click()
  await expect(name).toHaveValue('测试下级')
  await expect(phone).toHaveValue('13800000000')
  expect(writes).toEqual([])
})

/** 暂停第一次提交，验证在途保护；第二次清空可选资料必须显式传 null。 */
test('TC-R16 仅发送三项规范化资料，防止重复保存并按当前筛选刷新', async ({ page }) => {
  const pending = Promise.withResolvers()
  const { state, row, edit, dialog, name, phone, position, save, writes } =
    await personnel(page, { beforeSave: () => pending.promise })
  await page.getByLabel('搜索人员').fill('fixture-member')
  await page.getByRole('button', { name: '查询', exact: true }).click()
  await expect(edit).toBeVisible()
  await page.getByLabel('搜索人员').fill('未提交的筛选')
  await edit.click()
  await name.fill(' 张华 ')
  await phone.fill(' 13900000000 ')
  await position.fill(' 部门主管 ')
  const beforeSave = state.calls.length
  try {
    await save.click()
    await expect(save).toBeDisabled()
    // 即使表单收到第二次提交事件，在途请求也不得重发。
    await dialog.locator('form').dispatchEvent('submit')
  } finally {
    pending.resolve()
  }
  await expect(dialog).toBeHidden()
  await expect(row).toContainText('张华')
  await expect(row).toContainText('13900000000')
  await expect(row).toContainText('部门主管')
  await expect(row).toContainText('测试角色')
  expect(writes).toEqual([{ name: '张华', phone: '13900000000', position: '部门主管' }])
  const refresh = state.calls.slice(beforeSave).find(call => call.method === 'GET' && call.path === '/api/users')
  expect(refresh?.query.get('q')).toBe('fixture-member')

  await edit.click()
  await phone.clear()
  await position.fill('  ')
  await save.click()
  await expect(dialog).toBeHidden()
  await expect(row.getByRole('cell', { name: '未提供', exact: true })).toHaveCount(2)
  expect(writes[1]).toEqual({ name: '张华', phone: null, position: null })
  expect(state.errors).toEqual([])
  expect(state.denied).toEqual([])
})

/** 标识冲突时保留草稿，允许只修正号码后再次保存。 */
test('TC-R16 手机号冲突保留草稿和原列表，修正后才能更新', async ({ page }) => {
  const { row, edit, dialog, name, phone, save, writes } = await personnel(page, {
    beforeSave: attempt => attempt === 1
      ? { status: 409, json: { code: 'DATA_CONFLICT', message: '手机号已被占用' } }
      : null,
  })
  await edit.click()
  await name.fill('李欣')
  await phone.fill('13800000001')
  await save.click()
  await expect(dialog.getByRole('alert')).toContainText('手机号已被占用')
  await expect(name).toHaveValue('李欣')
  await expect(phone).toHaveValue('13800000001')
  await expect(row).toContainText('测试下级')
  await phone.fill('13800000002')
  await save.click()
  await expect(dialog).toBeHidden()
  await expect(row).toContainText('李欣')
  await expect(row).toContainText('13800000002')
  expect(writes).toHaveLength(2)
})

/** 保留路由但目标已越界时，不能从仍打开的表单重复发起原写操作。 */
test('TC-R16 保存时范围失效，提示拒绝且隐藏保存', async ({ page }) => {
  const { state, edit, dialog, phone, save, writes } = await personnel(page, {
    beforeSave: () => ({
      status: 403,
      json: { code: 'MANAGEMENT_SCOPE_DENIED', message: '目标不在管理范围内' },
    }),
  })
  await edit.click()
  await phone.fill('13800000001')
  const beforeSave = state.calls.length
  await save.click()
  await expect(dialog.getByRole('alert')).toContainText('目标不在管理范围内')
  await hidden(save)
  await dialog.locator('form').dispatchEvent('submit')
  await dialog.getByRole('button', { name: '取消', exact: true }).click()
  await expect(dialog).toBeHidden()
  expect(writes).toHaveLength(1)
  expect(state.calls.slice(beforeSave).some(call => call.path === '/api/me')).toBe(true)
  expect(state.errors).toEqual([])
})
