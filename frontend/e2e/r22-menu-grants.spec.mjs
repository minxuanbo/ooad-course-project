import { expect, test } from '@playwright/test'
import { login, api, nav } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

/** 直接核对已入库的菜单及其关联，避免只验证前端的兼容分组。 */
test('TC-R22 真实目录的人员菜单映射两项读取，写按钮独立，登录无子项', async ({ page }) => {
  await login(page)
  const roots = await api(page, '/permissions/tree?systemId=1')
  const loginNode = roots.find(item => item.login)
  expect(loginNode.code).toBe('rbac.login')
  expect(loginNode.children).toHaveLength(0)
  const menus = roots.filter(item => item.code.startsWith('rbac.') && item.type === 'MENU' && !item.login)
  expect(menus).toHaveLength(7)
  const constraints = menus.find(item => item.code === 'rbac.roles.constraints.menu')
  expect(constraints.children.filter(child => child.includedInMenu).map(child => child.code))
    .toEqual(['rbac.roles.constraints.read'])
  expect(constraints.children.filter(child => !child.includedInMenu).map(child => child.code).sort())
    .toEqual(['rbac.roles.constraints.create', 'rbac.roles.constraints.remove', 'rbac.roles.constraints.write'])
  const catalog = roots.flatMap(node => [node, ...node.children]).filter(item => item.code.startsWith('rbac.'))
  expect(catalog).toHaveLength(52)
  expect(catalog.map(item => item.code)).not.toContain('rbac.overview.read')
  // 验收库另有两个演示权限和一个演示 API，不计入正式目录。
  const resources = await api(page, '/api-resources?systemId=1&page=0&size=100')
  expect(resources.items.filter(item => item.path !== '/api/ui-fixture')).toHaveLength(47)
  for (const [code, expected] of [
    ['rbac.users.import', ['GET /api/users/import/template', 'POST /api/users/import/confirm', 'POST /api/users/import/preview']],
    ['rbac.systems.delete', ['DELETE /api/systems/{id}/registration']],
    ['rbac.roles.delete', ['DELETE /api/roles/{id}']],
  ]) {
    const button = catalog.find(node => node.code === code)
    expect(button).toMatchObject({ type: 'BUTTON', includedInMenu: false })
    const mapping = await api(page, '/permissions/' + button.id + '/apis')
    expect(mapping.items.map(item => item.method + ' ' + item.path).sort()).toEqual(expected)
  }
  const assigned = new Set((await api(page, '/roles/1/permissions')).ids)
  for (const item of menus) expect(assigned.has(item.id), item.code).toBe(true)
  const menu = roots.find(item => item.code === 'rbac.workspace')
  expect(menu.type).toBe('MENU')
  const covered = menu.children.filter(item => item.includedInMenu).map(item => item.code)
  expect(covered.sort()).toEqual(['rbac.departments.tree.read', 'rbac.users.read'])
  expect(menu.children.find(item => item.code === 'rbac.users.create').includedInMenu).toBe(false)
  await nav(page, '资源与API')
  const directory = page.getByRole('list', { name: '权限目录节点' })
  await expect(directory.getByRole('button', { name: /^展开/ })).toHaveCount(6)
  await expect(directory.getByRole('button', { name: '展开授权约束菜单' })).toBeVisible()
  await directory.getByRole('button', { name: '人员管理菜单 菜单', exact: true }).click()
  await directory.getByRole('button', { name: '展开人员管理菜单' }).click()
  await expect(directory.getByRole('button', { name: '新增员工 按钮' })).toBeVisible()
  const reads = page.getByRole('group', { name: '菜单包含的查看权限' })
  await expect(reads).toContainText('查询人员')
  await expect(reads).toContainText('查看部门树')
  await expect(page.locator('.mapped-api')).toHaveCount(2)
  const routes = await page.locator('.mapped-api code').allTextContents()
  expect(routes.sort()).toEqual(['/api/departments/tree', '/api/users'])
  await page.locator('.resource-layout').screenshot({ path: test.info().outputPath('personnel-menu.png') })
})
