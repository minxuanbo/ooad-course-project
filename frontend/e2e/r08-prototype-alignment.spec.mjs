import { test, expect } from '@playwright/test'
import { mkdir } from 'node:fs/promises'
import { directory, preview } from './prototype-alignment.fixture.mjs'

test('TC-R08 原型五页与人员页在桌面和窄屏可用，刷新统一放在标题右侧', async ({ page }) => {
  const errors = []
  page.on('pageerror', (error) => errors.push(error.message))
  await preview(page)
  await mkdir(directory, { recursive: true })
  for (const width of [1440, 768, 390]) {
    await page.setViewportSize({ width, height: width === 1440 ? 1000 : 844 })
    for (const [path, title, filename] of [
      ['/', '工作台', 'workbench'],
      ['/departments', '部门管理', 'departments'],
      ['/roles', '角色与权限', 'roles'],
      ['/resources', '资源与API', 'resources'],
      ['/logs', '鉴权日志', 'logs'],
      ['/users', '人员管理', 'users'],
    ]) {
      await page.goto(path)
      await expect(page.getByRole('heading', { name: title, exact: true, level: 1 })).toBeVisible()
      await expect(
        page.locator('#page-actions').getByRole('button', { name: '刷新', exact: true }),
      ).toBeEnabled()
      expect(
        await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1),
        title + ' overflow at ' + width,
      ).toBe(true)
      await expect(
        page.getByRole('navigation', { name: '管理工作区' }).locator('a.active'),
      ).toHaveCount(1)
      if (width === 1440)
        await page.screenshot({ path: directory + '/' + filename + '.png', fullPage: true })
    }
  }
  expect(errors).toEqual([])
})

test('TC-R08 缺少操作权限时隐藏按钮，无映射读取权限时不请求详情', async ({ page }) => {
  const { requests } = await preview(page, [
    'GET /api/roles',
    'GET /api/systems',
    'GET /api/permissions/tree',
  ])
  await page.goto('/roles')
  await expect(page.getByRole('button', { name: '查询', exact: true })).toBeEnabled()
  await expect(page.getByRole('button', { name: '新建角色', exact: true })).toHaveCount(0)
  const role = page.getByRole('row').filter({ hasText: 'SYSTEM_ADMIN' })
  await expect(role.getByRole('button', { name: '编辑', exact: true })).toHaveCount(0)
  await expect(role.getByRole('button', { name: '查看权限', exact: true })).toHaveCount(0)
  await page.goto('/resources')
  await expect(page.getByText('当前没有读取映射的权限。')).toBeVisible()
  await expect(page.getByRole('button', { name: '查看映射', exact: true })).toHaveCount(0)
  expect(requests.some((item) => /^\/permissions\/\d+\/apis$/.test(item.path))).toBe(false)
})

test('TC-R08 仅授API目录或权限树读取时有可用资源入口，无隐含系统列表请求', async ({ page }) => {
  for (const capability of ['GET /api/api-resources', 'GET /api/permissions/tree']) {
    const context = await page.context().browser().newContext()
    const isolated = await context.newPage()
    const { requests } = await preview(isolated, [capability])
    await isolated.goto('/')
    await isolated
      .getByRole('navigation', { name: '管理工作区' })
      .getByRole('link', { name: '资源与API' })
      .click()
    await expect(isolated.getByRole('heading', { level: 1, name: '资源与API' })).toBeVisible()
    await expect(isolated.getByLabel('所属系统')).toBeDisabled()
    if (capability.includes('api-resources'))
      await expect(isolated.locator('tbody tr')).toHaveCount(20)
    else {
      const tree = isolated.locator('.permission-tree')
      await expect(tree.locator('.permission-choice')).toHaveCount(5)
      const groups = await tree.getByRole('button', { name: /^展开/ }).all()
      for (const toggle of groups.reverse()) await toggle.click()
      await expect(tree.locator('.permission-choice')).toHaveCount(29)
      await expect(tree.getByText('查看总览')).toHaveCount(0)
    }
    await expect(isolated.getByRole('alert')).toHaveCount(0)
    expect(requests.some((item) => item.path === '/systems')).toBe(false)
    await context.close()
  }
})
