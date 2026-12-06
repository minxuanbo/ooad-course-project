import { test, expect } from '@playwright/test'
import { fixture, hidden, openDepartmentMembers } from './permission-actions.fixture.mjs'

const directoryGrants = ['GET /api/departments', 'GET /api/users']
const roleGrants = [
  'GET /api/users/{id}/roles',
  'GET /api/users/{id}/assignable-roles',
  'PUT /api/users/{id}/roles',
]

/** 局部管理者从部门节点授撤可编辑角色，锁定关联始终保留。 */
test('TC-R08 从所属部门节点授予并撤回角色，保留锁定项', async ({ page }) => {
  const state = await fixture(page, [...directoryGrants, ...roleGrants], { localScope: true })
  const members = await openDepartmentMembers(page, '测试部门')
  const row = members.getByRole('row').filter({ hasText: 'fixture-member' })
  const editor = page.getByRole('dialog', { name: '测试下级 · 当前角色', exact: true })
  const adjustment = row.getByRole('button', { name: '调整角色', exact: true })

  await adjustment.click()
  await expect(editor.getByRole('button', { name: '移除ID 7', exact: true })).toHaveCount(0)
  await page.keyboard.press('Escape')
  await expect(adjustment).toBeFocused()
  for (const selected of [true, false]) {
    await adjustment.click()
    await editor.getByRole('checkbox', { name: /测试部门角色/ }).setChecked(selected)
    await editor.getByRole('button', { name: '保存完整集合', exact: true }).click()
    await editor.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
    await expect(editor).toHaveCount(0)
    await expect(row).toBeVisible()
    await expect(row.getByText('测试部门角色', { exact: true })).toHaveCount(selected ? 1 : 0)
  }
  expect(state.people[0].roles.map((item) => item.id)).toEqual([7])
  expect(state.calls.filter((call) => call.method === 'PUT').map((call) => call.path))
    .toEqual(['/api/users/2/roles', '/api/users/2/roles'])
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 范围外员工可查角色，不能通过目录发起候选或保存请求。 */
test('TC-R08 范围外员工的角色详情保持只读', async ({ page }) => {
  const state = await fixture(page, [...directoryGrants, ...roleGrants], { localScope: true })
  const members = await openDepartmentMembers(page, '其他部门')
  await members.getByRole('row').filter({ hasText: 'fixture-outside' })
    .getByRole('button', { name: '查看角色', exact: true }).click()
  const editor = page.getByRole('dialog', { name: '测试范围外人员 · 当前角色', exact: true })
  await expect(editor.getByText('已选 0 项', { exact: true })).toBeVisible()
  await hidden(editor.getByRole('button', { name: '查询', exact: true }))
  await hidden(editor.getByRole('button', { name: '保存完整集合', exact: true }))
  expect(state.calls.filter((call) => call.path === '/api/users').map((call) => call.query.get('departmentId')))
    .toEqual(['2'])
  expect(state.calls.some((call) => call.path.endsWith('/assignable-roles') || call.method === 'PUT')).toBe(false)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 三个角色接口权限独立，缺写权限时仍可按需读取候选。 */
for (const missing of roleGrants) {
  test(`TC-R08 缺少 ${missing} 时禁用对应部门角色操作`, async ({ page }) => {
    const grants = [...directoryGrants, ...roleGrants.filter((grant) => grant !== missing)]
    const state = await fixture(page, grants, { localScope: true })
    const members = await openDepartmentMembers(page, '测试部门')
    const view = members.getByRole('row').filter({ hasText: 'fixture-member' })
      .getByRole('button', { name: '查看角色', exact: true })
    const editor = page.getByRole('dialog', { name: '测试下级 · 当前角色', exact: true })
    if (missing === roleGrants[0]) {
      await hidden(view)
      await expect(editor).toHaveCount(0)
    } else {
      await view.click()
      await expect(editor.getByText('已选 1 项', { exact: true })).toBeVisible()
      const query = editor.getByRole('button', { name: '查询', exact: true })
      if (missing === roleGrants[2]) {
        await expect(query).toBeEnabled()
        await editor.getByRole('textbox', { name: '搜索候选', exact: true }).fill('测试部门角色')
        await query.click()
        await expect(editor.getByRole('checkbox', { name: /测试部门角色/ })).toBeDisabled()
        expect(state.calls.some((call) => call.path.endsWith('/assignable-roles') &&
          call.query.get('q') === '测试部门角色')).toBe(true)
      } else {
        await hidden(query)
      }
      await hidden(editor.getByRole('button', { name: '保存完整集合', exact: true }))
    }
    expect(state.calls.some((call) => call.path.endsWith('/assignable-roles'))).toBe(missing === roleGrants[2])
    expect(state.calls.some((call) => call.method === 'PUT')).toBe(false)
    expect(state.denied).toEqual([])
    expect(state.errors).toEqual([])
  })
}
