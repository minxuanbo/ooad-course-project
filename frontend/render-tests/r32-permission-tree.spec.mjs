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
  await login.check()
  await expect(menu).not.toBeChecked()
  await expect(read).not.toBeChecked()
  await grants.getByRole('button', { name: '折叠文档管理', exact: true }).click()
  await expect(read).toBeHidden()
  const search = grants.getByRole('textbox', { name: '搜索角色授权', exact: true })
  await search.fill('查询文档')
  await expect(login).toBeVisible()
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
test('TC-R32 只读角色摘要优先显示登录及已有菜单和按钮', async ({ page }) => {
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
  await expect(items.nth(2)).toContainText('按钮')
  await expect(dialog.getByRole('button', { name: '保存完整集合' })).toHaveCount(0)
  expect(requests).not.toContain('/api/permissions/tree')
})

/** 菜单已覆盖的基础读取不再重复选授，原直接授予仍能撤销。 */
test('TC-R32 菜单基础读取不重复列为候选，撤销旧授权不勾选菜单', async ({ page }) => {
  const nodes = [{ id: 1, name: '登录管理端', code: 'rbac.login', type: 'BUTTON', login: true, enabled: true, children: [
    { id: 2, name: '人员管理', code: 'workspace', type: 'MENU', enabled: true, children: [
      { id: 3, name: '查询人员', code: 'members.read', type: 'API', enabled: true, includedInMenu: true },
      { id: 4, name: '查看部门树', code: 'department-tree.read', type: 'API', enabled: true, includedInMenu: true },
      { id: 5, name: '查看人员角色', code: 'roles.read', type: 'API', enabled: true, includedInMenu: false },
    ] },
  ] }]
  const { dialog, requests, writes } = await openRoleEditor(page, { ids: [1, 4, 22] }, nodes)
  const tree = dialog.getByRole('list', { name: '候选权限树' })
  const menu = tree.getByRole('checkbox', { name: '人员管理 菜单', exact: true })
  const historicalRead = tree.getByRole('checkbox', { name: '查看部门树 基础读取', exact: true })
  const newCoveredRead = tree.getByRole('checkbox', { name: '查询人员 基础读取', exact: true })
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
  await expect(directory.getByRole('button', { name: '查询人员 基础读取', exact: true })).toBeVisible()
})

/** 新应用能从编辑表单将菜单保存到登录资格下。 */
test('TC-R32 新应用生成的登录资格可作为菜单的上级', async ({ page }) => {
  const state = await openConfiguration(page, 'new')
  await page.getByRole('button', { name: '菜单与权限', exact: true }).click()
  await page.getByRole('button', { name: '新增权限', exact: true }).click()
  await page.getByRole('combobox', { name: '权限类型', exact: true }).selectOption('MENU')
  const parent = page.getByRole('combobox', { name: '上级菜单', exact: true })
  await expect(parent.getByRole('option', { name: '登录应用 · LOGIN', exact: true })).toBeAttached()
  await parent.selectOption('LOGIN')
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect.poll(() => state.writes.length).toBe(1)
  expect(state.writes[0].plan.permissions).toMatchObject([
    { code: 'LOGIN', type: 'MENU', parentCode: null },
    { code: 'permission-1', type: 'MENU', parentCode: 'LOGIN' },
  ])
})
