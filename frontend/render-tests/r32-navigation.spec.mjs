import { test, expect } from '@playwright/test'
import { disabled, fixture } from './permission-actions.fixture.mjs'

test('TC-R32 人员菜单基础读取与侧栏、快捷入口和直达规则保持一致', async ({ page }) => {
  const state = await fixture(page, [
    'GET /api/overview', 'GET /api/users', 'GET /api/departments/tree',
  ])
  const navigation = page.getByRole('navigation', { name: '管理工作区' })
  const shortcuts = page.locator('.overview-shortcuts')
  for (const surface of [navigation, shortcuts]) {
    await expect(surface.getByRole('link', { name: '人员管理', exact: true })).toBeVisible()
    await expect(surface.getByRole('link', { name: '部门管理', exact: true })).toHaveCount(0)
  }

  await page.goto('/departments')
  await expect(page).toHaveURL(/\/$/)
  await page.goto('/users')
  const row = page.getByRole('row').filter({ hasText: 'fixture-member' })
  await expect(row).toBeVisible()
  await expect(page.getByRole('combobox', { name: '部门及下级' })).toBeEnabled()
  await disabled(row.getByRole('button', { name: '停用', exact: true }))
  await disabled(row.getByRole('button', { name: '调动归属', exact: true }))
  expect(state.calls.some(({ path }) => path === '/api/departments/tree')).toBe(true)
  expect(state.calls.some(({ path }) => path === '/api/departments')).toBe(false)
  expect(state.calls.every(({ method, path }) => method === 'GET' || path === '/api/auth/login')).toBe(true)
  expect(state.denied).toEqual([])
})

test('TC-R32 旧人员列表只读授权不依赖新增的菜单基础读取集合', async ({ page }) => {
  const state = await fixture(page, ['GET /api/users'])
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  await expect(page.getByRole('row').filter({ hasText: 'fixture-member' })).toBeVisible()
  await expect(page.getByRole('combobox', { name: '部门及下级' })).toBeDisabled()
  expect(state.calls.some(({ path }) => path === '/api/departments/tree')).toBe(false)
  expect(state.denied).toEqual([])
})

for (const canReadResources of [true, false]) {
  test(`TC-R32 直达RBAC应用配置时按资源目录读取权${canReadResources ? '跳转' : '拒绝跳转'}`, async ({ page }) => {
    const grants = ['GET /api/systems/{id}/onboarding']
    if (canReadResources) grants.push('GET /api/permissions/tree')
    const state = await fixture(page, grants)
    await page.route('**/api/systems/41/onboarding', (route) => route.fulfill({
      status: 409,
      json: { code: 'ONBOARDING_RBAC_RESERVED', message: 'RBAC自身请在资源与API中维护' },
    }))

    await page.goto('/applications/41/onboarding')
    if (canReadResources) {
      await expect(page).toHaveURL(/\/resources$/)
      await expect(page.getByRole('heading', { name: '资源与API', level: 1 })).toBeVisible()
    } else {
      await expect(page).toHaveURL(/\/applications\/41\/onboarding$/)
      await expect(page.getByRole('alert')).toContainText('RBAC自身请在资源与API中维护')
      expect(state.calls.some(({ path }) => path === '/api/permissions/tree')).toBe(false)
    }
    expect(state.denied).toEqual([])
  })
}

test('TC-R32 失去当前菜单后隐藏旧工作区和已读数据', async ({ page }) => {
  const grants = ['GET /api/users', 'PATCH /api/users/{id}/status']
  const state = await fixture(page, grants, { revokeStatus: true })
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  const row = page.getByRole('row').filter({ hasText: 'fixture-member' })
  await row.getByRole('button', { name: '停用', exact: true }).click()
  const reads = state.calls.filter(({ path }) => path === '/api/me').length
  const listReads = state.calls.filter(({ path }) => path === '/api/users').length

  grants.splice(grants.indexOf('GET /api/users'), 1)
  await page.getByRole('dialog').getByRole('button', { name: '确认停用', exact: true }).click()

  const unavailable = page.getByRole('heading', { name: '当前页面不可用', exact: true })
  await expect(unavailable).toBeVisible()
  await expect(unavailable).toBeFocused()
  await expect(row).toHaveCount(0)
  await expect(page.getByRole('dialog')).toHaveCount(0)
  await expect(page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true })).toHaveCount(0)
  expect(state.calls.filter(({ path }) => path === '/api/me')).toHaveLength(reads + 1)
  expect(state.calls.filter(({ path }) => path === '/api/users')).toHaveLength(listReads)
})

test('TC-R32 仍可访问人员菜单时仅停用失败，保留操作对话框', async ({ page }) => {
  const state = await fixture(page, ['GET /api/users', 'PATCH /api/users/{id}/status'], {
    revokeStatus: true,
  })
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  const row = page.getByRole('row').filter({ hasText: 'fixture-member' })
  await row.getByRole('button', { name: '停用', exact: true }).click()
  const dialog = page.getByRole('dialog')
  const confirm = dialog.getByRole('button', { name: '确认停用', exact: true })
  await confirm.click()
  await expect(dialog).toContainText('测试权限已撤销')
  await expect(confirm).toBeDisabled()
  await expect(row).toContainText('启用')
  expect(state.calls.filter(({ method }) => method === 'PATCH')).toHaveLength(1)
})

test('TC-R32 撤销登录资格后退出当前工作区并清理本机令牌', async ({ page }) => {
  const state = await fixture(page, ['GET /api/users', 'PATCH /api/users/{id}/status'], {
    revokeStatus: true,
  })
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  const row = page.getByRole('row').filter({ hasText: 'fixture-member' })
  await row.getByRole('button', { name: '停用', exact: true }).click()
  const listReads = state.calls.filter(({ path }) => path === '/api/users').length
  await page.route('**/api/me', (route) => route.fulfill({
    status: 403,
    json: { code: 'MANAGEMENT_ACCESS_DENIED', message: '测试登录资格已撤销' },
  }))
  await page.getByRole('dialog').getByRole('button', { name: '确认停用', exact: true }).click()

  await expect(page).toHaveURL(/\/login$/)
  await expect(page.getByRole('heading', { name: '欢迎登录', exact: true })).toBeVisible()
  await expect(page.getByRole('status')).toContainText('测试登录资格已撤销')
  await expect(page.getByRole('navigation')).toHaveCount(0)
  await expect(page.getByRole('dialog')).toHaveCount(0)
  expect(await page.evaluate(() => sessionStorage.getItem('rbacToken'))).toBeNull()
  expect(state.calls.filter(({ path }) => path === '/api/users')).toHaveLength(listReads)
})

test('TC-R32 候选读取被拒且本人核验超时时暂停页面，恢复后仍可提交跨应用草稿', async ({ page }) => {
  const state = await fixture(page, [
    'GET /api/roles', 'GET /api/roles/{id}/permissions', 'PUT /api/roles/{id}/permissions',
    'GET /api/systems', 'GET /api/permissions/tree',
  ])
  const applications = [{ id: 1, name: '管理应用' }, { id: 2, name: '课程应用' }]
  const firstApplication = [
    { id: 9, name: '测试菜单', type: 'MENU', enabled: true },
    { id: 10, name: '查看管理资料', type: 'BUTTON', enabled: true },
  ]
  const secondApplication = [{ id: 20, name: '查看课程资料', type: 'MENU', enabled: true }]
  let identityTimeout = false
  let draftSaved
  await page.route('**/api/systems', (route) =>
    route.fulfill({ json: { code: 'OK', data: applications } }))
  await page.route('**/api/me', (route) =>
    identityTimeout ? route.abort('timedout') : route.fallback())
  await page.route('**/api/permissions/tree?*', (route) => {
    const systemId = new URL(route.request().url()).searchParams.get('systemId')
    if (systemId === '2' && identityTimeout) {
      return route.fulfill({
        status: 403, json: { code: 'PERMISSION_DENIED', message: '测试候选访问被拒绝' },
      })
    }
    return route.fulfill({ json: { code: 'OK', data: systemId === '2' ? secondApplication : firstApplication } })
  })
  await page.route('**/api/roles/7/permissions', (route) => {
    if (route.request().method() !== 'PUT') return route.fallback()
    draftSaved = route.request().postDataJSON().ids
    return route.fulfill({ json: { code: 'OK', data: { roleId: 7, ids: draftSaved } } })
  })

  await page.getByRole('navigation').getByRole('link', { name: '角色与权限', exact: true }).click()
  await page.getByRole('button', { name: '配置权限', exact: true }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByRole('checkbox', { name: /查看管理资料/ }).check()

  identityTimeout = true
  await dialog.getByRole('combobox', { name: '所属系统' }).selectOption('2')
  const paused = page.getByRole('heading', { name: '暂时无法核验权限', exact: true })
  await expect(paused).toBeFocused()
  await expect(dialog).toHaveCount(0)
  await expect(page.getByRole('button', { name: '保存完整集合', exact: true })).toHaveCount(0)
  expect(draftSaved).toBeUndefined()

  identityTimeout = false
  await page.getByRole('button', { name: '重新核验权限', exact: true }).click()
  await expect(dialog.getByRole('combobox', { name: '所属系统' })).toHaveValue('2')
  await dialog.getByRole('button', { name: '重试候选', exact: true }).click()
  await dialog.getByRole('checkbox', { name: /查看课程资料/ }).check()
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await dialog.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  expect(draftSaved).toEqual([9, 10, 20])
  expect(state.errors).toEqual([])
})

test('TC-R32 重新核验确认撤销角色权限读取时，只关闭原授权表单', async ({ page }) => {
  const grants = ['GET /api/roles', 'GET /api/roles/{id}/permissions', 'PUT /api/roles/{id}/permissions']
  await fixture(page, grants)
  await page.getByRole('navigation').getByRole('link', { name: '角色与权限', exact: true }).click()
  await page.getByRole('button', { name: '配置权限', exact: true }).click()
  const dialog = page.getByRole('dialog')
  const identityUnavailable = (route) => route.abort('timedout')
  await page.route('**/api/me', identityUnavailable)
  await page.route('**/api/roles/7/permissions', (route) => {
    if (route.request().method() !== 'PUT') return route.fallback()
    return route.fulfill({
      status: 403, json: { code: 'PERMISSION_DENIED', message: '测试保存权限已撤销' },
    })
  })
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await dialog.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
  const retry = page.getByRole('button', { name: '重新核验权限', exact: true })
  await expect(retry).toBeVisible()

  grants.splice(1)
  await page.unroute('**/api/me', identityUnavailable)
  await retry.click()
  await expect(page.getByRole('row').filter({ hasText: '测试角色' })).toBeVisible()
  await expect(page.getByRole('button', { name: '查看权限', exact: true })).toBeDisabled()
  await expect(page.locator('dialog')).toHaveCount(0)
})

for (const revoked of ['菜单与按钮', 'API资源']) {
  test(`TC-R32 资源页撤销${revoked}读取后清除旧内容并切换到可读目录`, async ({ page }) => {
    const revokesTree = revoked === '菜单与按钮'
    const revokedRead = revokesTree ? 'GET /api/permissions/tree' : 'GET /api/api-resources'
    const grants = [
      'GET /api/permissions/tree', 'GET /api/api-resources',
      'PATCH /api/permissions/{id}', 'PATCH /api/api-resources/{id}',
    ]
    const state = await fixture(page, grants)
    await page.getByRole('navigation').getByRole('link', { name: '资源与API', exact: true }).click()
    if (!revokesTree) await page.getByRole('button', { name: 'API资源', exact: true }).click()

    const oldContent = revokesTree
      ? page.getByRole('heading', { name: '测试菜单', exact: true })
      : page.getByRole('row').filter({ hasText: '/fixture' })
    await expect(oldContent).toBeVisible()
    await page.getByRole('button', { name: revokesTree ? '编辑属性' : '启停设置', exact: true }).click()
    await page.route(revokesTree ? '**/api/permissions/9' : '**/api/api-resources/11', (route) => {
      grants.splice(grants.indexOf(revokedRead), 1)
      return route.fulfill({
        status: 403, json: { code: 'PERMISSION_DENIED', message: '测试目录读取权已撤销' },
      })
    })
    const dialog = page.getByRole('dialog')
    await dialog.getByRole('button', { name: '保存', exact: true }).click()
    await dialog.getByRole('button', { name: '确认保存共享配置', exact: true }).click()

    await expect(page.locator('dialog')).toHaveCount(0)
    await expect(oldContent).toHaveCount(0)
    await expect(page.getByRole('button', { name: revoked, exact: true })).toBeDisabled()
    const remaining = revokesTree ? 'API资源' : '菜单与按钮'
    await expect(page.getByRole('button', { name: remaining, exact: true })).toHaveAttribute('aria-pressed', 'true')
    if (revokesTree) await expect(page.getByRole('row').filter({ hasText: '/fixture' })).toBeVisible()
    else await expect(page.getByRole('heading', { name: '测试菜单', exact: true })).toBeVisible()
    expect(state.denied).toEqual([])
    expect(state.errors).toEqual([])
  })
}

test('TC-R32 撤销映射读取时关闭旧映射编辑器并清除关联详情', async ({ page }) => {
  const mappingRead = 'GET /api/permissions/{id}/apis'
  const grants = ['GET /api/permissions/tree', mappingRead]
  const state = await fixture(page, grants)
  await page.getByRole('navigation').getByRole('link', { name: '资源与API', exact: true }).click()
  const currentMapping = page.locator('.mapped-api').filter({ hasText: '/fixture' })
  await expect(currentMapping).toBeVisible()
  grants.splice(grants.indexOf(mappingRead), 1)
  await page.getByRole('button', { name: '查看映射', exact: true }).click()

  await expect(page.getByRole('button', { name: '查看映射', exact: true })).toBeDisabled()
  await expect(page.locator('dialog')).toHaveCount(0)
  await expect(currentMapping).toHaveCount(0)
  await expect(page.getByRole('heading', { name: '已映射API —' })).toBeVisible()
  await expect(page.getByRole('heading', { name: '测试菜单', exact: true })).toBeVisible()
  expect(state.errors).toEqual([])
})
