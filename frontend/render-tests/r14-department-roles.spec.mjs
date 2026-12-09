import { test, expect } from '@playwright/test'
import { hidden, fixture } from './permission-actions.fixture.mjs'

const readGrants = ['GET /api/departments', 'GET /api/roles']
const ownerRole = {
  id: 8, code: 'dept-view', name: '直属部门角色', enabled: true,
  type: 'DEPARTMENT_CUSTOM', ownerDepartmentId: 1, ownerDepartmentName: '测试部门',
}
const childRole = {
  id: 9, code: 'project-view', name: '下级项目角色', enabled: true,
  type: 'DEPARTMENT_CUSTOM', ownerDepartmentId: 11, ownerDepartmentName: '测试下级项目',
}
const globalRole = { id: 10, code: 'global-view', name: '全局角色', enabled: true, type: 'GLOBAL_CUSTOM' }

/** 从所选部门打开该节点的部门自定义角色列表。 */
async function openDepartmentRoles(page, name) {
  await page.getByRole('navigation').getByRole('link', { name: '部门管理', exact: true }).click()
  await page.getByRole('list', { name: '部门目录节点' }).getByText(name, { exact: true }).click()
  await page.getByRole('region', { name, exact: true })
    .getByRole('button', { name: '部门角色', exact: true }).click()
  return page.getByRole('dialog', { name: `${name} · 可用角色`, exact: true })
}

/** 节点列表分页查询当前部门可用角色。 */
test('TC-R14 从部门节点按当前可用关系查角色', async ({ page }) => {
  const state = await fixture(page, readGrants, { roleCatalog: [ownerRole, childRole, globalRole] })
  const drawer = await openDepartmentRoles(page, '测试部门')
  await expect(drawer.getByRole('button', { name: '查询', exact: true })).toBeEnabled()
  await expect(drawer.getByText(ownerRole.name, { exact: true })).toBeVisible()
  await expect(drawer.getByText(childRole.name, { exact: true })).toHaveCount(0)
  await expect(drawer.getByText(globalRole.name, { exact: true })).toHaveCount(0)
  const roleRequests = state.calls.filter(({ method, path }) => method === 'GET' && path === '/api/roles')
  expect(roleRequests.map(({ query }) => [query.get('type'), query.get('availableToDepartmentId')]))
    .toEqual([[null, '1']])
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

test('TC-R14 部门可从共享目录添加和移除课程接入角色', async ({ page }) => {
  const reusable = { id: 15, code: 'teacher', name: '课程教师资格',
    type: 'APPLICATION_PRESET', applicationName: '课程管理系统', enabled: true }
  const state = await fixture(page, [...readGrants, 'PATCH /api/departments/{id}'],
    { roleCatalog: [ownerRole, reusable] })
  const drawer = await openDepartmentRoles(page, '测试部门')
  await drawer.getByRole('button', { name: '选择已有角色', exact: true }).click()
  const row = drawer.getByRole('row').filter({ hasText: reusable.name })
  await row.getByRole('button', { name: '设为可用', exact: true }).click()
  await expect(row).toHaveCount(0)
  await expect(drawer.getByText('暂无待添加的角色。', { exact: false })).toBeVisible()
  await drawer.getByRole('button', { name: '返回可用角色', exact: true }).click()
  await expect(row).toBeVisible()
  await row.getByRole('button', { name: '移除可用关系', exact: true }).click()
  await expect(row).toHaveCount(0)
  expect(state.departmentRuleChanges).toEqual([
    { departmentId: 1, roleId: 15, roleAllowed: true },
    { departmentId: 1, roleId: 15, roleAllowed: false },
  ])
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 局部领导可读本节点角色，持有写路由也必须满足部门定义所需的管理员资格。 */
test('TC-R14 局部领导只读部门角色定义和已选权限', async ({ page }) => {
  const state = await fixture(page, [
    ...readGrants, 'GET /api/roles/{id}/permissions',
    'POST /api/roles', 'PATCH /api/roles/{id}', 'PUT /api/roles/{id}/permissions',
  ], { localScope: true, roleCatalog: [ownerRole] })
  const drawer = await openDepartmentRoles(page, '测试部门')
  const row = drawer.getByRole('row').filter({ hasText: ownerRole.name })
  await hidden(drawer.getByRole('button', { name: '选择已有角色', exact: true }))
  await hidden(row.getByRole('button', { name: '编辑', exact: true }))
  await hidden(row.getByRole('button', { name: '停用', exact: true }))
  await row.getByRole('button', { name: '查看权限', exact: true }).click()
  const permissions = page.getByRole('dialog', { name: ownerRole.name + ' · 权限配置', exact: true })
  await expect(permissions.getByText('已选 1 项', { exact: true })).toBeVisible()
  await hidden(permissions.getByRole('button', { name: '保存完整集合', exact: true }))
  expect(state.calls.some(({ method, path }) => method !== 'GET' && path.startsWith('/api/roles')))
    .toBe(false)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 已知角色可从全组织目录直接维护，不额外要求部门目录权限。 */
test('TC-R14 全局目录维护部门角色无需重查部门，无需部门目录即可创建共享角色', async ({ page }) => {
  const state = await fixture(page, [
    'GET /api/roles', 'GET /api/roles/{id}/permissions',
    'POST /api/roles', 'PATCH /api/roles/{id}', 'PUT /api/roles/{id}/permissions',
  ], { roleCatalog: [ownerRole, globalRole, {
    id: 17, code: 'seed-manager', name: '内置角色示例',
    enabled: true, type: 'SYSTEM_BUILTIN', managementLevel: 3,
  }] })
  await page.getByRole('navigation').getByRole('link', { name: '角色与权限', exact: true }).click()
  await expect(page.getByRole('columnheader')).toHaveText(['角色名称', '角色编码', '状态', '操作'])
  await expect(page.getByRole('combobox', { name: '角色类型', exact: true })).toHaveCount(0)
  const builtin = page.getByRole('row').filter({ hasText: 'seed-manager' })
  await expect(builtin).not.toContainText('部门经理')
  await builtin.getByRole('button', { name: '编辑', exact: true }).click()
  const builtinEditor = page.getByRole('dialog', { name: '编辑角色定义', exact: true })
  await expect(builtinEditor.getByText(/管理级别|部门经理/)).toHaveCount(0)
  await builtinEditor.getByRole('button', { name: '取消', exact: true }).click()
  const row = page.getByRole('row').filter({ hasText: ownerRole.name })
  await expect(row.getByRole('button', { name: '配置权限', exact: true })).toBeEnabled()
  await expect(row.getByRole('button', { name: '编辑', exact: true })).toBeEnabled()
  await expect(row.getByRole('button', { name: '停用', exact: true })).toBeEnabled()
  await row.getByRole('button', { name: '编辑', exact: true }).click()
  const editor = page.getByRole('dialog', { name: '编辑角色定义', exact: true })
  await expect(editor.getByText(/历史归属|管理级别/)).toHaveCount(0)
  await expect(editor.getByRole('combobox')).toHaveCount(0)
  await editor.getByRole('button', { name: '取消', exact: true }).click()
  const globalRow = page.getByRole('row').filter({ hasText: globalRole.name })
  await expect(globalRow.getByRole('button', { name: '编辑', exact: true })).toBeEnabled()
  await page.getByRole('button', { name: '新建角色', exact: true }).click()
  const form = page.getByRole('dialog', { name: '新建空权限角色', exact: true })
  await expect(form.getByLabel('角色编码', { exact: true })).toBeVisible()
  await expect(form.getByRole('combobox', { name: '角色类型' })).toHaveCount(0)
  expect(state.calls.some(({ path }) => path.startsWith('/api/departments'))).toBe(false)
})

/** 共享角色创建只保存定义，配置部门由节点独立提交。 */
test('TC-R14 角色页创建独立于组织节点的共享角色', async ({ page }) => {
  const state = await fixture(page, ['GET /api/roles', 'POST /api/roles'])
  await page.getByRole('navigation').getByRole('link', { name: '角色与权限', exact: true }).click()
  await page.getByRole('button', { name: '新建角色', exact: true }).click()
  const form = page.getByRole('dialog', { name: '新建空权限角色', exact: true })
  await form.getByLabel('角色编码', { exact: true }).fill('new-department-role')
  await form.getByLabel('角色名称', { exact: true }).fill('部门新角色')
  await form.getByRole('button', { name: '保存', exact: true }).click()
  await expect(form).toBeHidden()
  expect(state.createdRoles).toEqual([{
    id: 100, code: 'new-department-role', name: '部门新角色',
    type: 'GLOBAL_CUSTOM', enabled: true,
  }])
  expect(state.calls.some(({ path }) => path.startsWith('/api/departments'))).toBe(false)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 已获角色读取与保存权时，权限候选仍需独立的读取权。 */
test('TC-R14 缺少权限树读取权时保留已选权限且不查询候选', async ({ page }) => {
  const state = await fixture(page, [
    ...readGrants, 'GET /api/roles/{id}/permissions', 'PUT /api/roles/{id}/permissions',
  ], { roleCatalog: [ownerRole] })
  const drawer = await openDepartmentRoles(page, '测试部门')
  await drawer.getByRole('button', { name: '配置权限', exact: true }).click()
  const permissions = page.getByRole('dialog', { name: ownerRole.name + ' · 权限配置', exact: true })
  await expect(permissions.getByText('已选 1 项', { exact: true })).toBeVisible()
  expect(state.calls.some(({ path }) => path === '/api/permissions/tree')).toBe(false)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 提交前资格变化时保留同一节点的草稿和拒绝反馈。 */
test('TC-R14 部门角色定义被拒后保留草稿并禁用提交', async ({ page }) => {
  const state = await fixture(page, [
    ...readGrants, 'PATCH /api/roles/{id}',
  ], { roleCatalog: [ownerRole], revokeRoleDefinition: true })
  const drawer = await openDepartmentRoles(page, '测试部门')
  await drawer.getByRole('button', { name: '编辑', exact: true }).click()
  const editor = page.getByRole('dialog', { name: '编辑角色定义', exact: true })
  await editor.getByLabel('角色名称', { exact: true }).fill('未提交的部门角色名称')
  await editor.getByRole('button', { name: '保存', exact: true }).click()
  await editor.getByRole('button', { name: '确认保存共享配置', exact: true }).click()
  await expect(editor.getByRole('alert')).toContainText('测试中的定义资格已撤销')
  await expect(editor.getByLabel('角色名称', { exact: true })).toHaveValue('未提交的部门角色名称')
  await hidden(editor.getByRole('button', { name: '确认保存共享配置', exact: true }))
  expect(state.calls.filter(({ method }) => method === 'PATCH')).toHaveLength(1)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})
