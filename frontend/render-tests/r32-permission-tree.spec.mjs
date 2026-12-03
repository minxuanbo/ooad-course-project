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

/** 角色只读用户可查看真实名称与业务类型，无需新增权限树读取能力。 */
test('TC-R32 只读角色摘要优先显示登录及已有菜单和按钮', async ({ page }) => {
  const requests = []
  const user = { id: 1, name: '只读管理员', globalScope: true, routes: [
    { method: 'GET', path: '/api/roles' },
    { method: 'GET', path: '/api/roles/{id}/permissions' },
  ] }
  const responses = {
    '/api/auth/login': { token: 'fixture-token', user, expiresIn: 3600 },
    '/api/me': { user },
    '/api/roles': { items: [{ id: 3, name: '观察角色', type: 'GLOBAL_CUSTOM', enabled: true }], total: 1 },
    '/api/roles/3/permissions': { roleId: 3, ids: [7, 6, 8], items: [
      { id: 7, systemId: 2, name: '文档管理', type: 'MENU', login: false },
      { id: 6, systemId: 2, name: '登录文档应用', type: 'BUTTON', login: true },
      { id: 8, systemId: 2, name: '下载文档', type: 'API', login: false },
    ] },
  }
  await page.route('**/api/**', async route => {
    const path = new URL(route.request().url()).pathname
    requests.push(path)
    const data = responses[path]
    await route.fulfill({ status: data ? 200 : 403, json: { code: data ? 'OK' : 'FORBIDDEN', data } })
  })

  await page.goto('/login')
  await page.getByLabel('工号或手机号', { exact: true }).fill('fixture')
  await page.getByLabel('登录密码', { exact: true }).fill('fixture-password')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await page.getByRole('navigation').getByRole('link', { name: '角色与权限', exact: true }).click()
  await page.getByRole('button', { name: '查看权限', exact: true }).click()
  const dialog = page.getByRole('dialog')
  const items = dialog.locator('.selection-chip')
  await expect(items.first()).toContainText('登录文档应用')
  await expect(items.first()).toContainText('登录资格')
  await expect(items.nth(1)).toContainText('文档管理')
  await expect(items.nth(1)).toContainText('菜单')
  await expect(items.nth(2)).toContainText('下载文档')
  await expect(items.nth(2)).toContainText('按钮')
  await expect(dialog.getByRole('button', { name: '保存完整集合' })).toBeDisabled()
  expect(requests).not.toContain('/api/permissions/tree')
})
