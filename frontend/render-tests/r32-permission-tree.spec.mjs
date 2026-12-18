import { expect, test } from '@playwright/test'
import { openConfiguration } from './onboarding.fixture.mjs'

/** 登录名称来自已登记的资格，展开、筛选与选择各自独立。 */
test('TC-R32 角色授权先显示登录，搜索保留祖先且勾选父级不改变后代授权', async ({ page }) => {
  const state = await openConfiguration(page, 'tree')
  await page.getByRole('button', { name: '角色授权', exact: true }).click()
  const grants = page.getByRole('group', { name: '该角色在当前应用的权限' })
  const login = grants.getByRole('checkbox', { name: '登录应用（ENTER_DOC）', exact: true })
  const menu = grants.getByRole('checkbox', { name: '文档管理（DOC_MENU）', exact: true })
  const read = grants.getByRole('checkbox', { name: '查询文档（DOC_READ）', exact: true })
  await expect(grants.getByRole('checkbox').first()).toHaveAccessibleName('登录应用（ENTER_DOC）')
  await expect(grants).not.toContainText('GET /documents')
  await expect(grants.getByRole('button', { name: '折叠登录应用' })).toHaveCount(0)
  expect((await login.boundingBox()).x).toBe((await menu.boundingBox()).x)
  await login.check()
  await expect(menu).not.toBeChecked()
  await expect(read).not.toBeChecked()
  await grants.getByRole('button', { name: '折叠文档管理', exact: true }).click()
  await expect(read).toBeHidden()
  const search = grants.getByRole('textbox', { name: '搜索角色授权', exact: true })
  await search.fill('查询文档')
  await expect(login).toHaveCount(0)
  await expect(menu).toBeVisible()
  await expect(read).toBeVisible()
  await search.clear()
  await expect(read).toBeHidden()
  await menu.check()
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect.poll(() => state.writes.length).toBe(1)
  expect(state.writes[0].plan.roleGrants[0].permissionCodes).toEqual(['ENTER_DOC', 'DOC_MENU'])
  expect(state.writes[0].plan.permissions[0].parentCode).toBeNull()
  expect(state.errors).toEqual([])
})

/** 在实际角色页读取授权，夹具只提供当前用例声明的路径。 */
async function openRoleEditor(page, assigned, tree) {
  const requests = []
  const writes = []
  const routes = [
    { method: 'GET', path: '/api/roles' },
    { method: 'GET', path: '/api/roles/{id}/permissions' },
    { method: 'GET', path: '/api/permissions/tree' },
  ]
  if (tree) routes.push({ method: 'PUT', path: '/api/roles/{id}/permissions' })
  const user = { id: 1, name: '测试管理员', globalScope: true, routes }
  const responses = {
    '/api/auth/login': { token: 'fixture-token', user, expiresIn: 3600 },
    '/api/me': { user },
    '/api/roles': { items: [{ id: 3, name: '观察角色', type: 'GLOBAL_CUSTOM', enabled: true }], total: 1 },
    '/api/roles/3/permissions': { roleId: 3, ...assigned },
    '/api/permissions/tree': tree,
  }
  await page.route('**/api/**', async route => {
    const request = route.request()
    const path = new URL(request.url()).pathname
    requests.push(path)
    if (path === '/api/roles/3/permissions' && request.method() === 'PUT') {
      writes.push(request.postDataJSON().ids)
    }
    const data = responses[path]
    await route.fulfill({ status: data ? 200 : 403, json: { code: data ? 'OK' : 'FORBIDDEN', data } })
  })

  await page.goto('/login')
  await page.getByLabel('工号或手机号', { exact: true }).fill('fixture')
  await page.getByLabel('登录密码', { exact: true }).fill('fixture-password')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await page.getByRole('navigation').getByRole('link', { name: '角色与权限', exact: true }).click()
  await page.getByRole('button', { name: tree ? '配置权限' : '查看权限', exact: true }).click()
  return { dialog: page.getByRole('dialog'), requests, writes }
}

/** 角色只读用户可查看真实名称与业务类型，无需新增权限树读取能力。 */
test('TC-R32 只读角色摘要按登录、菜单和接口的实际类型展示', async ({ page }) => {
  const { dialog, requests } = await openRoleEditor(page, { ids: [7, 6, 8], items: [
    { id: 7, systemId: 2, name: '文档管理', type: 'MENU', login: false },
    { id: 6, systemId: 2, name: '登录文档应用', type: 'BUTTON', login: true },
    { id: 8, systemId: 2, name: '下载文档', type: 'API', login: false },
  ] })
  const items = dialog.locator('.selection-chip')
  await expect(items.first()).toContainText('登录文档应用')
  await expect(items.first()).toContainText('登录资格')
  await expect(items.nth(1)).toContainText('文档管理')
  await expect(items.nth(1)).toContainText('菜单')
  await expect(items.nth(2)).toContainText('下载文档')
  await expect(items.nth(2)).toContainText('接口')
  await expect(dialog.getByRole('button', { name: '保存完整集合' })).toHaveCount(0)
  expect(requests).not.toContain('/api/permissions/tree')
})

/** 菜单已覆盖的基础读取不再重复选授，原直接授予仍能撤销。 */
test('TC-R32 菜单基础读取不重复列为候选，撤销旧授权不勾选菜单', async ({ page }) => {
  const nodes = [{ id: 1, name: '登录管理端', code: 'rbac.login', type: 'BUTTON', login: true, enabled: true, children: [
    { id: 2, name: '人员管理', code: 'workspace', type: 'MENU', enabled: true, children: [
      { id: 3, name: '查询人员', code: 'members.read', type: 'API', enabled: true, includedInMenu: true },
      { id: 4, name: '查看部门树', code: 'department-tree.read', type: 'API', enabled: true, includedInMenu: true },
      { id: 5, name: '查看人员角色', code: 'roles.read', type: 'BUTTON', enabled: true, includedInMenu: false },
    ] },
  ] }]
  const { dialog, requests, writes } = await openRoleEditor(page, { ids: [1, 4, 22] }, nodes)
  const tree = dialog.getByRole('list', { name: '候选权限树' })
  const menu = tree.getByRole('checkbox', { name: '人员管理 菜单', exact: true })
  const historicalRead = tree.getByRole('checkbox', { name: '查看部门树 接口', exact: true })
  const newCoveredRead = tree.getByRole('checkbox', { name: '查询人员 接口', exact: true })
  await expect(menu).not.toBeChecked()
  await expect(historicalRead).toBeChecked()
  await expect(newCoveredRead).toHaveCount(0)
  await expect(tree.getByRole('checkbox', { name: '查看人员角色 按钮', exact: true })).toBeVisible()

  await tree.getByRole('button', { name: '折叠人员管理', exact: true }).click()
  const search = dialog.getByRole('textbox', { name: '搜索候选', exact: true })
  await search.fill('查询人员')
  await search.press('Enter')
  await expect(menu).toBeVisible()
  await expect(newCoveredRead).toHaveCount(0)
  await search.clear()
  await expect(historicalRead).toHaveCount(0)
  expect(requests.filter(path => path === '/api/permissions/tree')).toHaveLength(1)
  await tree.getByRole('button', { name: '展开人员管理', exact: true }).click()
  await historicalRead.click()
  await expect(historicalRead).toHaveCount(0)
  await expect(menu).not.toBeChecked()
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await dialog.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  expect(writes).toEqual([[1, 22]])

  await page.getByRole('navigation').getByRole('link', { name: '资源与API', exact: true }).click()
  const directory = page.getByRole('list', { name: '权限目录节点' })
  await expect(directory.getByRole('button', { name: '查询人员 接口', exact: true })).toHaveCount(0)
  await directory.getByRole('button', { name: '人员管理 菜单', exact: true }).click()
  await expect(page.getByRole('group', { name: '菜单包含的查看权限' })).toContainText('查询人员')
})

/** 独立登录资格不承担业务菜单的父级。 */
test('TC-R32 新应用登录资格不能作为菜单的上级', async ({ page }) => {
  const state = await openConfiguration(page, 'new')
  await page.getByRole('button', { name: '菜单与权限', exact: true }).click()
  await page.getByRole('button', { name: '新增权限', exact: true }).click()
  await page.getByRole('combobox', { name: '权限类型', exact: true }).selectOption('MENU')
  const parent = page.getByRole('combobox', { name: '上级菜单', exact: true })
  await expect(parent.getByRole('option', { name: '登录应用 · LOGIN', exact: true })).toHaveCount(0)
  await expect(parent.getByRole('option', { name: '无上级' })).toBeAttached()
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect.poll(() => state.writes.length).toBe(1)
  expect(state.writes[0].plan.permissions).toMatchObject([
    { code: 'LOGIN', type: 'MENU', parentCode: null },
    { code: 'permission-1', type: 'MENU', parentCode: null },
  ])
})

/** 使用真实目录短码，区分菜单自带的读取与普通独立操作。 */
test('TC-R32 资源目录与角色授权按页面展示菜单，基础读取可追溯', async ({ page }) => {
  const item = (id, code, name, type = 'BUTTON', children = []) =>
    ({ id, code, name, type, enabled: true, children, systemId: 1 })
  const read = (...args) => ({ ...item(...args), includedInMenu: true })
  const tree = [
    item(1, 'rbac.login', '登录RBAC', 'MENU'),
    item(2, 'rbac.workspace', '人员管理', 'MENU', [
      read(3, 'rbac.users.read', '查询人员'),
      read(4, 'rbac.departments.tree.read', '查看部门树'),
      item(5, 'rbac.users.create', '新增员工'),
      item(6, 'rbac.users.roles.candidates.read', '查询可授予角色', 'API'),
    ]),
    item(7, 'rbac.departments.menu', '部门管理', 'MENU', [read(8, 'rbac.departments.read', '查看部门目录')]),
    item(9, 'rbac.overview.menu', '总览', 'MENU', [read(10, 'rbac.overview.read', '查看总览')]),
  ]
  const { dialog, writes } = await openRoleEditor(page, { ids: [] }, tree)
  const candidates = dialog.getByRole('list', { name: '候选权限树' })
  await candidates.getByRole('checkbox', { name: '人员管理菜单 菜单', exact: true }).check()
  await expect(dialog.locator('.selection-chip')).toHaveText('人员管理菜单 ×')
  await candidates.getByRole('button', { name: '展开人员管理菜单' }).click()
  await expect(candidates.getByRole('checkbox', { name: '新增员工 按钮' })).not.toBeChecked()
  await expect(candidates.getByRole('checkbox', { name: /查询人员|查看部门树/ })).toHaveCount(0)
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await dialog.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  expect(writes).toEqual([[2]])
  await page.getByRole('navigation').getByRole('link', { name: '资源与API' }).click()
  const directory = page.getByRole('list', { name: '权限目录节点' })
  const entries = directory.locator('.permission-choice')
  await expect(entries.first()).toContainText('登录RBAC')
  await expect(entries.nth(1)).toContainText('总览菜单')
  await expect(entries.nth(2)).toContainText('部门管理菜单')
  await expect(entries.nth(3)).toContainText('人员管理菜单')
  await expect(entries.filter({ hasText: /查询人员|查看部门树|查看总览|查看部门目录/ })).toHaveCount(0)
  await expect(entries).toHaveCount(4)
  await directory.getByRole('button', { name: '展开人员管理菜单' }).click()
  await expect(directory.getByRole('button', { name: '查询可授予角色 接口' })).toBeVisible()
  await expect(directory.getByRole('button', { name: '新增员工 按钮' })).toBeVisible()
  await page.getByRole('textbox', { name: '搜索权限名称或编码' }).fill('查看部门树')
  await directory.getByRole('button', { name: '人员管理菜单 菜单', exact: true }).click()
  const reads = page.getByRole('group', { name: '菜单包含的查看权限' })
  await expect(reads).toContainText('查询人员')
  await reads.getByRole('button', { name: '查看部门树' }).click()
  await expect(page.locator('.permission-fields')).toContainText('rbac.departments.tree.read')
  await page.getByRole('button', { name: '返回人员管理菜单' }).click()
  await expect(page.locator('.permission-fields')).toContainText('rbac.workspace')
})

/** 已有课程的原始父级不影响选权展示、搜索、保存和资源目录。 */
test('TC-R32 课程登录与菜单同级，折叠课程管理菜单后学期管理菜单仍可见', async ({ page }) => {
  const tree = [{ id: 7, name: '应用登录资格', code: 'LOGIN', login: true, enabled: true, type: 'MENU', children: [
    { id: 8, name: '课程管理菜单', code: 'MCO', type: 'MENU', enabled: true, children: [
      { id: 9, name: '审核课程', code: 'MCOR', type: 'BUTTON', enabled: true },
    ] },
    { id: 10, name: '学期管理菜单', code: 'MTR', type: 'MENU', enabled: true },
  ] }]
  const { dialog, writes } = await openRoleEditor(page, { ids: [7] }, tree)
  const candidates = dialog.getByRole('list', { name: '候选权限树' })
  const login = candidates.getByRole('checkbox', { name: '应用登录资格 登录资格' })
  const menu = candidates.getByRole('checkbox', { name: '课程管理菜单 菜单' })
  await expect(login).toBeChecked()
  await expect(candidates.getByRole('button', { name: /应用登录资格/ })).toHaveCount(0)
  expect((await login.boundingBox()).x).toBe((await menu.boundingBox()).x)
  await candidates.getByRole('button', { name: '折叠课程管理菜单' }).click()
  await expect(candidates.getByRole('checkbox', { name: /学期管理菜单/ })).toBeVisible()
  await menu.check()
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await dialog.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  expect(writes).toEqual([[7, 8]])
  await page.getByRole('navigation').getByRole('link', { name: '资源与API' }).click()
  await page.getByRole('button', { name: '课程管理菜单 菜单', exact: true }).click()
  await expect(page.locator('.permission-fields')).toContainText('无上级')
})

test('TC-R32 旧登录项临时切换后可以恢复，保存不改写原业务关联', async ({ page }) => {
  const state = await openConfiguration(page, 'legacy-login')
  await page.getByRole('button', { name: '菜单与权限', exact: true }).click()
  const login = page.getByRole('combobox', { name: '独立登录资格', exact: true })
  await login.selectOption('OTHER')
  await expect(login.locator('option[value="LOGIN"]')).toHaveCount(1)
  await login.selectOption('LOGIN')
  await page.getByRole('button', { name: '新增权限', exact: true }).click()
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect.poll(() => state.writes.length).toBe(1)
  const { plan } = state.writes[0]
  expect(plan.loginPermissionCode).toBe('LOGIN')
  expect(plan.permissions.find(item => item.code === 'DOC_MENU').parentCode).toBe('LOGIN')
})

/** 复现本地演示目录的全平铺响应，菜单展开与实际授权独立。 */
test('TC-R32 平铺目录在资源页和角色页都可展开，独立操作保留原编号', async ({ page }) => {
  const tree = [
    [1, 'rbac.overview.read', '查看总览'], [2, 'rbac.departments.read', '查看部门目录'],
    [3, 'rbac.departments.create', '新增下级部门'], [6, 'rbac.departments.tree.read', '查看部门树'],
    [7, 'rbac.users.read', '查询人员'], [8, 'rbac.users.create', '新增员工'], [29, 'rbac.login', '登录RBAC'],
  ].map(([id, code, name]) => ({
    id, code, name, type: 'BUTTON', systemId: 1, parentId: null, login: id === 29,
    enabled: true, includedInMenu: false, children: [],
  }))
  const { dialog, writes } = await openRoleEditor(page, { ids: [29] }, tree)
  const list = dialog.getByRole('list', { name: '候选权限树' })
  await list.getByRole('button', { name: '展开人员管理菜单' }).click({ timeout: 2500 })
  await list.getByRole('checkbox', { name: '新增员工 按钮' }).check()
  await expect(list.getByRole('checkbox', { name: '人员管理菜单 菜单' })).not.toBeChecked()
  await expect(list.getByRole('checkbox', { name: '查看部门树 独立查看项' })).not.toBeChecked()
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await dialog.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  expect(writes.map(ids => ids.sort((a, b) => a - b))).toEqual([[8, 29]])
  await page.getByRole('navigation').getByRole('link', { name: '资源与API' }).click()
  const directory = page.getByRole('list', { name: '权限目录节点' })
  await expect(directory.getByRole('button', { name: /展开总览|展开登录/ })).toHaveCount(0)
  await expect(directory.getByRole('button', { name: '新增下级部门 按钮' })).toHaveCount(0)
  await directory.getByRole('button', { name: '展开部门管理菜单' }).click()
  await directory.getByRole('button', { name: '新增下级部门 按钮' }).click()
  await expect(page.locator('.permission-fields')).toContainText('rbac.departments.create')
  await expect(page.locator('.permission-fields')).toContainText('无上级')
  await directory.getByRole('button', { name: '折叠部门管理菜单' }).click()
  const search = page.getByRole('textbox', { name: '搜索权限名称或编码' })
  await search.fill('新增员工')
  await expect(directory.getByRole('button', { name: '人员管理菜单 菜单' })).toBeVisible()
  await expect(directory.getByRole('button', { name: '新增员工 按钮' })).toBeVisible()
  await search.clear()
  await expect(directory.getByRole('button', { name: '新增员工 按钮' })).toHaveCount(0)
})
