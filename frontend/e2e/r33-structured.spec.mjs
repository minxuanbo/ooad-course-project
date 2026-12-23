import { test, expect } from '@playwright/test'
import { run, login, api, nav } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

const rolesPath = '/users/8/roles'
const managerPermissionsPath = '/roles/2/permissions'

/** 从工程部节点进入夹具员工行，返回有独立标题的角色编辑器。 */
async function openEngineeringEmployee(page) {
  await nav(page, '部门管理')
  await page.getByRole('list', { name: '部门目录节点' }).getByText('工程部', { exact: true }).click()
  await page.getByRole('region', { name: '工程部', exact: true })
    .getByRole('button', { name: '查看员工', exact: true }).click()
  const members = page.getByRole('dialog', { name: '工程部 · 员工名单', exact: true })
  await members.getByRole('textbox', { name: '搜索员工', exact: true }).fill('ui-user-08')
  await members.getByRole('button', { name: '查询', exact: true }).click()
  const row = members.getByRole('row').filter({ hasText: 'ui-user-08' })
  const editor = page.getByRole('dialog', { name: '验收员工08 · 当前角色', exact: true })
  return { row, editor }
}

/** 经部门名单授撤角色后，通过独立管理员会话回读实际关联。 */
test('TC-R33 部门经理从部门节点完成真实授撤并保留锁定角色', async ({ page, context }) => {
  const admin = await context.newPage()
  await login(admin)
  const original = (await api(admin, rolesPath)).roles.map((role) => role.id)
  const role = await api(admin, '/roles', 'POST', {
    code: 'ui-department-e2e-' + run,
    name: '验收部门角色' + run,
    type: 'DEPARTMENT_CUSTOM',
  })
  try {
    await api(admin, '/departments/2', 'PATCH', { roleId: role.id, roleAllowed: true })
    await api(admin, rolesPath, 'PUT', { ids: [4, 5] })
    await login(page, 'ui-manager')
    const { row, editor } = await openEngineeringEmployee(page)
    for (const grant of [true, false]) {
      await row.getByRole('button', { name: '调整角色', exact: true }).click()
      await expect(editor.getByRole('button', { name: '移除ID 5', exact: true })).toHaveCount(0)
      await editor.getByRole('textbox', { name: '搜索候选', exact: true }).fill(role.name)
      await editor.getByRole('button', { name: '查询', exact: true }).click()
      await editor.getByRole('checkbox', { name: new RegExp(role.name) }).setChecked(grant)
      await editor.getByRole('button', { name: '保存完整集合', exact: true }).click()
      await editor.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
      await expect(editor).toBeHidden()
      await expect(row.getByText(role.name, { exact: true })).toHaveCount(grant ? 1 : 0)
      const assigned = (await api(admin, rolesPath)).roles.map((item) => item.id)
      expect(new Set(assigned)).toEqual(new Set(grant ? [4, 5, role.id] : [4, 5]))
    }
  } finally {
    await api(admin, rolesPath, 'PUT', { ids: original })
    await api(admin, '/roles/' + role.id, 'PATCH', { enabled: false })
    await admin.close()
  }
})

/** 候选读取经过实际 API，缺少分配权限时完整集合不可修改。 */
test('TC-R33 保留候选读取权限但撤去角色写入后，候选只读可查', async ({ page, context }) => {
  const admin = await context.newPage()
  await login(admin)
  const { ids: permissions } = await api(admin, managerPermissionsPath)
  const permissionTree = await api(admin, '/permissions/tree')
  const personnel = permissionTree.find(item => item.code === 'rbac.workspace')
  const assignment = personnel?.children.find(item => item.code === 'rbac.users.roles.write')
  expect(assignment).toBeDefined()
  expect(permissions).toContain(assignment.id)
  const role = await api(admin, '/roles', 'POST', {
    code: 'ui-department-read-' + run,
    name: '验收只读候选' + run,
    type: 'DEPARTMENT_CUSTOM',
  })
  try {
    await api(admin, '/departments/2', 'PATCH', { roleId: role.id, roleAllowed: true })
    await api(admin, managerPermissionsPath, 'PUT', {
      ids: permissions.filter((id) => id !== assignment.id),
    })
    await login(page, 'ui-manager')
    const { row, editor } = await openEngineeringEmployee(page)
    await row.getByRole('button', { name: '查看角色', exact: true }).click()
    await editor.getByRole('textbox', { name: '搜索候选', exact: true }).fill(role.name)
    await editor.getByRole('button', { name: '查询', exact: true }).click()
    await expect(editor.getByRole('checkbox', { name: new RegExp(role.name) })).toBeDisabled()
    await expect(editor.getByRole('button', { name: '保存完整集合', exact: true })).toHaveCount(0)
  } finally {
    await api(admin, managerPermissionsPath, 'PUT', { ids: permissions })
    await api(admin, '/roles/' + role.id, 'PATCH', { enabled: false })
    await admin.close()
  }
})
