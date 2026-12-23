import { test, expect } from '@playwright/test'
import { fixture } from './personnel-permissions.fixture.mjs'

const BASE_GRANTS = ['GET /api/users', 'GET /api/departments/tree']

/** 只授登录即显示独立菜单，进入后读取按应用分组的本人权限。 */
test('TC-R08 我的权限从侧栏进入独立页面，显示角色和来源', async ({ page }) => {
  const state = await fixture(page, [])
  const navigation = page.getByRole('navigation', { name: '管理工作区' })
  const menu = navigation.getByRole('link', { name: '我的权限', exact: true })
  await expect(menu).toBeVisible()
  await expect(navigation.getByRole('link', { name: '人员管理', exact: true })).toHaveCount(0)
  await expect(page.getByRole('banner').getByText('我的权限', { exact: true })).toHaveCount(0)
  expect(state.calls.some(({ path }) => path === '/api/me/permissions')).toBe(false)

  await menu.click()
  await expect(page).toHaveURL(/\/my-permissions$/)
  await expect(menu).toHaveAttribute('aria-current', 'page')
  await expect(page.getByRole('heading', { name: '我的权限', level: 1 })).toBeVisible()
  await expect(page.getByRole('dialog')).toHaveCount(0)
  const details = page.getByRole('region', { name: '权限详情', exact: true })
  await expect(details).toContainText('权限管理系统')
  await expect(details).toContainText('登录RBAC')
  await expect(details).toContainText('测试角色')
  await expect(details).toContainText('课程系统')
  // 停用应用与停用来源角色分别标注停用。
  await expect(details.getByText('停用', { exact: true })).toBeVisible()
  await expect(details.getByText('课程角色 · 停用', { exact: true })).toBeVisible()
  await expect(details.getByRole('cell', { name: '登录资格', exact: true })).toBeVisible()
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])

  await page.reload()
  await expect(details).toContainText('测试角色')
})

/** 具读取权时可查看指定人员的有效权限及来源。 */
test('TC-R08 可查看不同部门人员的有效权限和来源角色', async ({ page }) => {
  const state = await fixture(page, [
    ...BASE_GRANTS,
    'GET /api/users/{id}/permissions',
    'GET /api/roles',
    'GET /api/authorization-logs',
  ])
  const navigation = page.getByRole('navigation', { name: '管理工作区' })
  const groups = navigation.locator('.nav-group')
  await expect(navigation.locator('.nav-label')).toHaveText(['个人工作区', '组织管理', '权限管理', '安全审计', '个人中心'])
  await expect(groups.last().getByRole('link')).toHaveText(['我的权限'])
  const organization = groups.filter({ hasText: '组织管理' })
  await organization.getByRole('link', { name: '人员管理', exact: true }).click()
  const row = page.getByRole('row').filter({ hasText: 'fixture-member' })
  await row.getByRole('button', { name: '有效权限', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: '测试下级 · 有效权限', exact: true })
  await expect(dialog).toBeVisible()
  const personnelMenu = dialog.getByRole('row').filter({ hasText: '人员管理菜单' })
  await expect(personnelMenu).toHaveCount(1)
  await expect(personnelMenu.locator('.badge')).toHaveCount(1)
  await expect(dialog.getByText('查询人员', { exact: true })).toHaveCount(0)
  await expect(dialog.getByText('查看部门树', { exact: true })).toHaveCount(0)
  await expect(dialog.getByRole('row').filter({ hasText: 'rbac.users.permissions.read' })
    .getByRole('cell', { name: '按钮', exact: true })).toBeVisible()
  await expect(dialog.getByRole('row').filter({ hasText: 'rbac.users.roles.candidates.read' })
    .getByRole('cell', { name: '接口', exact: true })).toBeVisible()
  await expect(dialog).toContainText('测试角色')
  await dialog.getByRole('button', { name: '关闭', exact: true }).last().click()
  const other = page.getByRole('row').filter({ hasText: 'outside-member' })
  await other.getByRole('button', { name: '有效权限', exact: true }).click()
  const otherDialog = page.getByRole('dialog', { name: '范围外员工 · 有效权限', exact: true })
  await expect(otherDialog).toContainText('测试角色')
  expect(state.calls.some(call => call.path === '/api/users/3/permissions')).toBe(true)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 独立的辅助接口不把接口角色误归为菜单来源。 */
test('TC-R08 人员菜单和独立部门树读取分别显示实际来源', async ({ page }) => {
  const permission = { systemId: 1, systemCode: 'rbac', type: 'BUTTON', navigationMenu: 'rbac.workspace' }
  await fixture(page, BASE_GRANTS, { selfPermissionItems: [
    { ...permission, id: 112, code: 'rbac.logs.menu', name: '鉴权日志菜单', type: 'MENU',
      sources: [{ roleId: 21, roleName: '人员角色', roleEnabled: true }] },
    { ...permission, id: 113, code: 'rbac.logs.detail.read', name: '查看日志详情', navigationMenu: null,
      sources: [{ roleId: 21, roleName: '人员角色', roleEnabled: true }] },
    { ...permission, id: 110, code: 'rbac.users.read', name: '查询人员',
      sources: [{ roleId: 21, roleName: '人员角色', roleEnabled: true }] },
    { ...permission, id: 111, code: 'rbac.departments.tree.read', name: '查看部门树',
      sources: [{ roleId: 22, roleName: '组织接口角色', roleEnabled: true }] },
  ] })
  await page.getByRole('link', { name: '我的权限', exact: true }).click()
  const details = page.getByRole('region', { name: '权限详情', exact: true })
  const menu = details.getByRole('row').filter({ hasText: '人员管理菜单' })
  await expect(menu).toContainText('人员角色')
  await expect(menu).not.toContainText('组织接口角色')
  const tree = details.getByRole('row').filter({ hasText: '查看部门树' })
  await expect(tree.getByRole('cell', { name: '独立查看项' })).toBeVisible()
  await expect(tree.getByRole('cell', { name: 'rbac.departments.tree.read' })).toBeVisible()
  await expect(tree).toContainText('组织接口角色')
  await expect(details).toContainText('鉴权日志菜单')
  await expect(details.getByRole('row').filter({ hasText: 'rbac.logs.detail.read' })
    .getByRole('cell', { name: '独立查看项' })).toBeVisible()
})

/** 缺读取权时隐藏按钮且不发起人员权限请求。 */
test('TC-R08 缺少读取权时隐藏有效权限入口', async ({ page }) => {
  const state = await fixture(page, BASE_GRANTS)
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  await expect(page.getByRole('row').filter({ hasText: 'fixture-member' })).toBeVisible()
  await expect(page.getByRole('row').filter({ hasText: 'outside-member' })).toBeVisible()
  await expect(page.getByRole('button', { name: '有效权限', exact: true })).toHaveCount(0)
  await expect(page.getByRole('dialog')).toHaveCount(0)
  expect(state.calls.some((call) => /\/users\/\d+\/permissions$/.test(call.path))).toBe(false)
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 无有效权限返回空提示，读取失败给出明确提示并可重试。 */
test('TC-R08 区分无有效权限与读取失败', async ({ page }) => {
  const empty = await fixture(page, [...BASE_GRANTS, 'GET /api/users/{id}/permissions'], {
    targetPermissionItems: [],
  })
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  await page.getByRole('row').filter({ hasText: 'fixture-member' })
    .getByRole('button', { name: '有效权限', exact: true }).click()
  await expect(page.getByRole('dialog')).toContainText('当前没有任何有效权限。')
  expect(empty.denied).toEqual([])
})

test('TC-R08 读取授权失效时显示拒绝且隐藏重试按钮', async ({ page }) => {
  const denied = await fixture(page, [...BASE_GRANTS, 'GET /api/users/{id}/permissions'], {
    permissionStatus: 403,
  })
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  await page.getByRole('row').filter({ hasText: 'fixture-member' })
    .getByRole('button', { name: '有效权限', exact: true }).click()
  const dialog = page.getByRole('dialog')
  await expect(dialog).toContainText('当前没有查看该人员有效权限的权限。')
  await expect(dialog.getByRole('button', { name: '重试', exact: true })).toHaveCount(0)
  expect(denied.errors).toEqual([])
})

/** 读取失败与授权拒绝、空集合各有独立反馈。 */
test('TC-R08 服务器读取失败单独提示且允许重试', async ({ page }) => {
  await fixture(page, [...BASE_GRANTS, 'GET /api/users/{id}/permissions'], { permissionStatus: 500 })
  await page.getByRole('link', { name: '人员管理', exact: true }).click()
  await page.getByRole('row').filter({ hasText: 'fixture-member' })
    .getByRole('button', { name: '有效权限', exact: true }).click()
  const dialog = page.getByRole('dialog')
  await expect(dialog.getByRole('alert')).toContainText('测试服务器读取失败')
  await expect(dialog.getByRole('button', { name: '重试', exact: true })).toBeVisible()
})

/** 下一次导航确认会话失效时回到登录，清除已加载的本人权限。 */
test('TC-R08 会话失效后卸载我的权限页面', async ({ page }) => {
  await fixture(page, BASE_GRANTS)
  await page.getByRole('link', { name: '我的权限', exact: true }).click()
  const details = page.getByRole('region', { name: '权限详情', exact: true })
  await expect(details).toContainText('测试角色')

  await page.route(url => url.pathname === '/api/me', async route => {
    await route.fulfill({ status: 401, json: { code: 'AUTHENTICATION_REQUIRED' } })
  })
  await page.getByRole('link', { name: '人员管理', exact: true }).click()
  await expect(page).toHaveURL(/\/login$/)
  await expect(details).toHaveCount(0)
  await expect(page.getByRole('link', { name: '我的权限', exact: true })).toHaveCount(0)
})

/** 导航后收到登录资格撤销响应时，重新确认身份并卸载页面。 */
test('TC-R08 读取本人权限时发现登录资格撤回，返回登录页', async ({ page }) => {
  await fixture(page, [])
  let revoked = false
  let rechecks = 0
  const denyLogin = route => route.fulfill({
    status: 403,
    json: { code: 'MANAGEMENT_ACCESS_DENIED', message: '当前账号未获 RBAC 登录权限。' },
  })
  await page.route(url => url.pathname === '/api/me', async route => {
    if (!revoked) return route.fallback()
    rechecks++
    await denyLogin(route)
  })
  await page.route('**/api/me/permissions', async route => {
    revoked = true
    await denyLogin(route)
  })

  await page.getByRole('link', { name: '我的权限', exact: true }).click()
  await expect(page).toHaveURL(/\/login$/)
  expect(rechecks).toBe(1)
  await expect(page.getByRole('region', { name: '权限详情', exact: true })).toHaveCount(0)
})

/** 直接打开本人权限路径仍先检查会话。 */
test('TC-R08 未登录时直达我的权限回到登录页', async ({ page }) => {
  let requested = false
  await page.route('**/api/me/permissions', async route => {
    requested = true
    await route.abort()
  })
  await page.goto('/my-permissions')
  await expect(page).toHaveURL(/\/login$/)
  await expect(page.getByRole('region', { name: '权限详情', exact: true })).toHaveCount(0)
  expect(requested).toBe(false)
})

/** 每条来源只占一个标签，直接配置与继承可以同时提供同一项权限。 */
test('TC-R08-A 本人页和人员弹窗按来源显示完整角色标签，窄屏可查看权限编码', async ({ page }) => {
  const supervisor = {
    roleId: 3, roleCode: 'supervisor', roleName: '业务主管', roleEnabled: true,
    assignedRoleId: 3, assignedRoleName: '业务主管', inherited: false,
  }
  const permission = {
    id: 110, code: 'rbac.departments.menu', name: '部门管理菜单',
    systemId: 1, systemCode: 'rbac', systemName: '权限管理系统', systemEnabled: true,
    parentId: null, type: 'MENU', login: false,
    sources: [
      { assignedRoleId: 1, assignedRoleName: '系统管理员', roleId: 1, roleCode: 'admin', roleName: '系统管理员',
        inherited: false, roleEnabled: true },
      { assignedRoleId: supervisor.roleId, assignedRoleName: supervisor.roleName,
        roleId: 2, roleCode: 'org-reader', roleName: '组织查询员',
        inherited: true, roleEnabled: true },
    ],
  }
  const state = await fixture(page, [...BASE_GRANTS, 'GET /api/users/{id}/permissions'], {
    selfPermissionItems: [permission], targetPermissionItems: [permission],
    selfExtraRoles: [supervisor], targetExtraRoles: [supervisor],
  })
  await page.getByRole('link', { name: '我的权限', exact: true }).click()
  const details = page.getByRole('region', { name: '权限详情', exact: true })
  const sources = details.getByRole('row').filter({ hasText: permission.name }).locator('.badge.blue')
  const labels = ['系统管理员', '业务主管 继承自 组织查询员']
  await expect(details.getByRole('columnheader')).toHaveText(['权限名称', '类型', '权限编码', '来源角色'])
  await expect(sources).toHaveText(labels)
  const roles = details.getByRole('region', { name: '已授角色' })
  await expect(roles).toContainText('业务主管')
  await expect(roles).not.toContainText('组织查询员')
  const count = details.getByText('共 1 项有效权限')
  await expect(count).toBeVisible()
  await count.click()
  await expect(sources.first()).toBeHidden()
  await count.click()
  await expect(sources.first()).toBeVisible()

  await page.setViewportSize({ width: 390, height: 844 })
  await expect(sources).toHaveText(labels)
  await expect(sources.last()).toBeInViewport()
  await details.getByLabel('查看部门管理菜单的权限编码').click()
  await expect(details.locator('code')).toHaveText(permission.code)
  await expect(details.locator('code')).toBeVisible()
  expect(await details.evaluate(region => region.scrollWidth <= region.clientWidth)).toBe(true)

  await page.setViewportSize({ width: 1280, height: 800 })
  await page.getByRole('link', { name: '人员管理', exact: true }).click()
  await page.getByRole('row').filter({ hasText: 'fixture-member' })
    .getByRole('button', { name: '有效权限', exact: true }).click()
  await expect(page.getByRole('dialog')).toBeVisible()
  await expect(sources).toHaveText(labels)
  expect(state.errors).toEqual([])
})
