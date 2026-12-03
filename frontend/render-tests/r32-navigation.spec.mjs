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
