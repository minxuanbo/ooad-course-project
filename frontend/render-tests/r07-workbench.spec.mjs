import { test, expect } from '@playwright/test'
import { fixture, submitLogin } from './login-render.fixture.mjs'

/** 多页应用只使用本人接口。未配置和非法地址不能拼出可点击链接。 */
test('TC-R07 工作台搜索、分页、安全跳转和窄屏布局', async ({ page }, info) => {
  const state = await fixture(page)
  const apps = [
    { name: '权限管理系统', code: 'rbac' },
    { name: '课程管理系统', code: 'course', entryUrl: 'https://example.org/course' },
    { name: '课程协作平台', code: 'project', entryUrl: 'https://example.org/project' },
    { name: '财务管理系统', code: 'finance' },
    { name: '图书管理系统', code: 'library', entryUrl: 'javascript:alert(1)' },
    { name: '科研管理系统', code: 'research', entryUrl: 'https://user:pw@example.org' },
    { name: '资产管理系统', code: 'asset', entryUrl: 'https://example.org/asset' },
  ]
  let failedSecondPage = false
  await page.route('**/api/me/workbench*', async route => {
    const query = new URL(route.request().url()).searchParams
    const page = Number(query.get('page')), size = Number(query.get('size'))
    if (page === 1 && !failedSecondPage) {
      failedSecondPage = true
      return route.fulfill({ status: 503, json: { code: 'UNAVAILABLE', message: '工作台暂不可用' } })
    }
    const rows = apps.filter(app => (app.code + app.name).includes(query.get('q') || ''))
    await route.fulfill({ json: { code: 'OK', data: {
      applications: rows.slice(page * size, page * size + size), total: rows.length, page, size,
      position: '工程师', historyAvailable: page !== 1,
      recent: page === 1 ? [] : [{ ...apps[6], occurredAt: '2026-12-17T05:01:00Z' }],
      previousLogin: page === 1 ? null : { occurredAt: '2026-12-17T03:08:48Z', maskedIp: '10.2.*.*' },
    } } })
  })
  await page.goto('/login')
  await submitLogin(page)
  const entries = page.locator('.app-entry')
  await expect(entries).toHaveCount(6)
  await expect(entries.getByRole('link')).toHaveCount(2)
  await expect(entries.locator('.tile.current')).toHaveCount(1)
  const sharedInitial = entries.filter({ has: page.locator('.tile', { hasText: '课' }) })
  await expect(sharedInitial.locator('strong')).toHaveText(['课程管理系统', '课程协作平台'])
  await expect(sharedInitial.locator('small')).toHaveText(['course', 'project'])
  await expect(sharedInitial.nth(1).getByRole('link')).toHaveAttribute('href', 'https://example.org/project')
  const link = page.getByRole('link', { name: /进入应用 课程管理系统/ })
  await expect(link).toHaveAttribute('href', 'https://example.org/course')
  await expect(link).toHaveAttribute('rel', 'noopener noreferrer')
  await expect(link).toHaveAttribute('target', '_blank')
  await expect(page.locator('.recent a')).toHaveAttribute('href', 'https://example.org/asset')
  await expect(page.getByText('10.2.*.*')).toBeVisible()
  await page.screenshot({ path: info.outputPath('portal-many.png'), fullPage: true })
  await page.setViewportSize({ width: 375, height: 800 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1)).toBe(true)
  await page.screenshot({ path: info.outputPath('portal-mobile.png'), fullPage: true })
  await page.getByRole('button', { name: '下一页' }).click()
  await page.getByRole('button', { name: '重试', exact: true }).click()
  await expect(page.getByText('登录记录暂时不可用')).toHaveCount(2)
  await expect(entries).toHaveCount(1)
  await expect(entries).toHaveText(/资产管理系统/)
  const search = page.getByRole('searchbox')
  await search.fill('course')
  await search.press('Enter')
  await expect(entries).toHaveText(/课程管理系统/)
  await search.fill('没有匹配')
  await search.press('Enter')
  await expect(page.getByText('未找到匹配的应用')).toBeVisible()
  await page.getByRole('button', { name: '清空' }).click()
  await expect(entries).toHaveCount(6)
  expect(state.calls.some(call => ['/api/users', '/api/overview', '/api/authorization-logs',
    '/api/systems', '/api/systems/page'].includes(call.path))).toBe(false)
  expect(state.errors).toEqual([])
})
