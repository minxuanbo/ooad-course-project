import { test, expect } from '@playwright/test'
import { setup } from './applications.fixture.mjs'

/** 第三个系统登记为停用，名称可在配置完成前单独编辑。 */
test('TC-R18 应用管理可新增第三系统并编辑名称', async ({ page }, testInfo) => {
  const state = await setup(page)
  await page.getByRole('navigation').getByRole('link', { name: '应用管理', exact: true }).click()
  await expect(page.getByRole('columnheader')).toHaveText(['系统名称', '稳定编码', '启用状态', '操作'])
  await page.getByRole('button', { name: '新增应用', exact: true }).click()
  const dialog = page.getByRole('dialog')
  await expect(dialog).toHaveAccessibleName('新增应用')
  await dialog.getByLabel('系统编码', { exact: true }).fill('third-system')
  await dialog.getByLabel('系统名称', { exact: true }).fill('第三个系统')
  await dialog.getByRole('button', { name: '保存', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  const row = page.getByRole('row').filter({ hasText: 'third-system' })
  await expect(row.getByRole('cell', { name: '已停用', exact: true })).toBeVisible()
  await expect(row.getByRole('button', { name: '启用', exact: true })).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('applications.png'), fullPage: true })
  await row.getByRole('button', { name: '编辑', exact: true }).click()
  await expect(dialog.getByRole('combobox')).toHaveCount(0)
  await dialog.getByLabel('系统名称', { exact: true }).fill('第三系统改名')
  await dialog.getByRole('button', { name: '保存', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  await expect(row).toContainText('第三系统改名')
  expect(state.writes.map((item) => item.method)).toEqual(['POST', 'PATCH'])
  expect(state.writes[1].body).toEqual({ name: '第三系统改名' })
  expect(state.rows.filter((item) => item.code === 'third-system')).toHaveLength(1)
  expect(state.errors).toEqual([])
})

/** 启停、筛选和兼容的旧待接入行使用一个启用状态。 */
test('TC-R18 单一启用状态支持筛选、停用和再次启用', async ({ page }) => {
  const state = await setup(page)
  state.rows.push({ id: 2, code: 'reports', name: '报表系统', enabled: true, connectionStatus: 'CONNECTED' })
  state.rows.push({ id: 3, code: 'new-reports', name: '待启用旧系统', enabled: true, connectionStatus: 'PENDING' })
  state.prepared.add('reports')
  await page.getByRole('navigation').getByRole('link', { name: '应用管理', exact: true }).click()
  const row = page.getByRole('row').filter({ hasText: '报表系统' })
  const filter = page.getByLabel(/启用状态/)
  const query = page.getByRole('button', { name: '查询', exact: true })
  const rbac = page.getByRole('row').filter({ hasText: 'RBAC权限管理' })
  const legacy = page.getByRole('row').filter({ hasText: '待启用旧系统' })
  await expect(row.getByRole('cell', { name: '已启用', exact: true })).toBeVisible()

  await row.getByRole('button', { name: '停用', exact: true }).click()
  await page.getByRole('button', { name: '确认停用', exact: true }).click()
  await expect(row.getByRole('cell', { name: '已停用', exact: true })).toBeVisible()
  expect(state.rows.find((system) => system.id === 2).connectionStatus).toBe('PENDING')
  await filter.selectOption({ label: '已停用' })
  await query.click()
  await expect(row).toBeVisible()
  await expect(rbac).toHaveCount(0)
  await expect(legacy.getByRole('cell', { name: '已停用', exact: true })).toBeVisible()
  await expect(legacy.getByRole('button', { name: '启用', exact: true })).toBeEnabled()

  await filter.selectOption({ label: '全部' })
  await query.click()
  await expect(rbac).toBeVisible()
  await row.getByRole('button', { name: '启用', exact: true }).click()
  await page.getByRole('button', { name: '确认启用', exact: true }).click()
  await expect(row.getByRole('cell', { name: '已启用', exact: true })).toBeVisible()
  await expect(page.locator('#notice')).toHaveText('应用启用状态已更新。')
  expect(state.writes).toEqual([
    { method: 'DELETE', path: '/api/systems/2', body: null },
    { method: 'PATCH', path: '/api/systems/2', body: { enabled: true } },
  ])
  expect(state.rows.find((system) => system.id === 2).connectionStatus).toBe('CONNECTED')
  expect(state.errors).toEqual([])
})

/** 启用校验失败时展示原因并提供直接配置入口。 */
test('TC-R18 未完成配置时启用被拒绝且可进入配置', async ({ page }) => {
  const state = await setup(page, 'direct')
  state.rows.push({ id: 2, code: 'reports', name: '报表系统', enabled: false, connectionStatus: 'PENDING' })
  await page.getByRole('navigation').getByRole('link', { name: '应用管理', exact: true }).click()
  const row = page.getByRole('row').filter({ hasText: '报表系统' })
  await row.getByRole('button', { name: '启用', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: '启用应用', exact: true })
  await dialog.getByRole('button', { name: '确认启用', exact: true }).click()
  await expect(dialog.getByRole('alert')).toContainText('应用未启用。')
  await expect(dialog.getByRole('alert')).toContainText('请先配置应用的登录资格')
  await expect(dialog.getByRole('alert')).not.toContainText('ONBOARDING_INVALID')
  expect(state.rows.find((system) => system.id === 2).enabled).toBe(false)
  await dialog.getByRole('button', { name: '配置应用', exact: true }).click()
  await expect(page.getByRole('heading', { name: '报表系统', exact: true })).toBeVisible()
})

/** 登记完成后，使用已获配置读取能力进入刚新增的应用。 */
test('TC-R18 登记后直接进入新应用的配置页', async ({ page }) => {
  const state = await setup(page, 'direct')
  await page.getByRole('navigation').getByRole('link', { name: '应用管理', exact: true }).click()
  await page.getByRole('button', { name: '新增应用', exact: true }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('系统编码', { exact: true }).fill('third-system')
  await dialog.getByLabel('系统名称', { exact: true }).fill('第三个系统')
  await dialog.getByRole('button', { name: '保存', exact: true }).click()

  await expect(page.getByRole('heading', { name: '应用配置', exact: true })).toBeVisible()
  await expect(page.getByRole('heading', { name: '第三个系统', exact: true })).toBeVisible()
  await expect(page.getByText('已停用', { exact: true })).toBeVisible()
  expect(state.writes).toEqual([
    { method: 'POST', path: '/api/systems', body: { code: 'third-system', name: '第三个系统' } },
  ])
  expect(state.calls).toContain('GET /api/systems/2/onboarding')
  expect(state.errors).toEqual([])
})

/** 图标和文字居中排列，不受行内 SVG 的文字基线影响。 */
test('TC-R18 新增应用的加号与文字间距及垂直居中', async ({ page }) => {
  await setup(page)
  await page.getByRole('navigation').getByRole('link', { name: '应用管理' }).click()
  const create = page.getByRole('button', { name: '新增应用', exact: true })
  await expect(create).toBeVisible()
  const metrics = await create.evaluate(button => {
    const icon = button.querySelector('svg').getBoundingClientRect()
    const rect = button.getBoundingClientRect()
    const range = document.createRange()
    range.selectNodeContents(button.lastChild)
    return {
      offset: Math.abs(icon.top + icon.height / 2 - rect.top - rect.height / 2),
      gap: range.getBoundingClientRect().left - icon.right,
    }
  })
  expect(metrics.offset).toBeLessThanOrEqual(1)
  expect(metrics.gap).toBeGreaterThanOrEqual(6)
})
