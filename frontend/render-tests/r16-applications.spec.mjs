import { test, expect } from '@playwright/test'
import { setup } from './applications.fixture.mjs'

/** 登记无需业务接口或地址，之后可编辑名称和入口。 */
test('TC-R16 应用管理可新增第三系统并编辑名称', async ({ page }, testInfo) => {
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
  await expect(row.getByRole('cell', { name: '已启用', exact: true })).toBeVisible()
  await expect(row.getByRole('button', { name: '停用', exact: true })).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('applications.png'), fullPage: true })
  await row.getByRole('button', { name: '编辑', exact: true }).click()
  await expect(dialog.getByRole('combobox')).toHaveCount(0)
  await dialog.getByLabel('系统名称', { exact: true }).fill('第三系统改名')
  await dialog.getByLabel('应用地址（可选）', { exact: true }).fill('https://app.example.org/login')
  await dialog.getByRole('button', { name: '保存', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  await expect(row).toContainText('第三系统改名')
  expect(state.writes.map((item) => item.method)).toEqual(['POST', 'PATCH'])
  expect(state.writes[1].body).toEqual({ name: '第三系统改名', entryUrl: 'https://app.example.org/login' })
  await row.getByRole('button', { name: '编辑', exact: true }).click()
  const address = dialog.getByLabel('应用地址（可选）', { exact: true })
  await expect(address).toHaveValue('https://app.example.org/login')
  await address.clear()
  await dialog.getByRole('button', { name: '保存', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  expect(state.writes[2].body).toEqual({ name: '第三系统改名', entryUrl: '' })
  expect(state.rows.filter((item) => item.code === 'third-system')).toHaveLength(1)
  expect(state.errors).toEqual([])
})

/** 筛选与启停都使用服务端返回的 enabled。 */
test('TC-R16 单一启用状态支持筛选、停用和再次启用', async ({ page }) => {
  const state = await setup(page)
  state.rows.push({ id: 2, code: 'reports', name: '报表系统', enabled: true })
  await page.getByRole('navigation').getByRole('link', { name: '应用管理', exact: true }).click()
  const row = page.getByRole('row').filter({ hasText: '报表系统' })
  const filter = page.getByLabel(/启用状态/)
  const query = page.getByRole('button', { name: '查询', exact: true })
  const rbac = page.getByRole('row').filter({ hasText: 'RBAC权限管理' })
  await expect(row.getByRole('cell', { name: '已启用', exact: true })).toBeVisible()

  await row.getByRole('button', { name: '停用', exact: true }).click()
  await page.getByRole('button', { name: '确认停用', exact: true }).click()
  await expect(row.getByRole('cell', { name: '已停用', exact: true })).toBeVisible()
  await filter.selectOption({ label: '已停用' })
  await query.click()
  await expect(row).toBeVisible()
  await expect(rbac).toHaveCount(0)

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
  expect(state.errors).toEqual([])
})

/** 有配置读取权时也留在应用列表。 */
test('TC-R16 登记后不跳转且应用默认启用', async ({ page }) => {
  const state = await setup(page, 'direct')
  await page.getByRole('navigation').getByRole('link', { name: '应用管理', exact: true }).click()
  await page.getByRole('button', { name: '新增应用', exact: true }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('系统编码', { exact: true }).fill('third-system')
  await dialog.getByLabel('系统名称', { exact: true }).fill('第三个系统')
  await dialog.getByLabel('应用地址（可选）', { exact: true }).fill('https://app.example.org')
  await dialog.getByRole('button', { name: '保存', exact: true }).click()
  await expect(page).toHaveURL(/\/applications$/)
  await expect(page.getByRole('row').filter({ hasText: '第三个系统' })).toContainText('已启用')
  expect(state.writes).toEqual([
    { method: 'POST', path: '/api/systems', body: { code: 'third-system', name: '第三个系统', entryUrl: 'https://app.example.org' } },
  ])
  expect(state.calls).not.toContain('GET /api/systems/2/configuration')
  expect(state.errors).toEqual([])
})

/** 图标和文字居中排列，不受行内 SVG 的文字基线影响。 */
test('TC-R16 新增应用的加号与文字间距及垂直居中', async ({ page }) => {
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

/** 新建时一并启用，缺少启用权限不能绕过检查。 */
test('TC-R16 仅有新增权限时隐藏新增入口', async ({ page }) => {
  await setup(page, 'create-only')
  await page.getByRole('navigation').getByRole('link', { name: '应用管理' }).click()
  await expect(page.getByRole('row').filter({ hasText: 'RBAC权限管理' })).toBeVisible()
  await expect(page.getByRole('button', { name: '新增应用' })).toHaveCount(0)
})

/** 非五级员工即使拥有应用写权限也不能变更受信任的入口。 */
test('TC-R16 四级可改名称但不能新增、启用或修改地址', async ({ page }) => {
  const state = await setup(page, 'rename')
  state.rows.push({ id: 2, code: 'example', name: '受信系统', enabled: false, entryUrl: 'https://app.example.org' })
  await page.getByRole('navigation').getByRole('link', { name: '应用管理' }).click()
  const row = page.getByRole('row').filter({ hasText: '受信系统' })
  await expect(row).toBeVisible()
  await expect(page.getByRole('button', { name: '新增应用' })).toHaveCount(0)
  await expect(row.getByRole('button', { name: '启用' })).toHaveCount(0)
  await row.getByRole('button', { name: '编辑' }).click()
  const dialog = page.getByRole('dialog')
  await expect(dialog.getByLabel(/应用地址/)).toHaveCount(0)
  await dialog.getByLabel('系统名称').fill('改名示例')
  await dialog.getByRole('button', { name: '保存' }).click()
  await expect(dialog).toHaveCount(0)
  expect(state.writes).toEqual([{ method: 'PATCH', path: '/api/systems/2', body: { name: '改名示例' } }])
})
