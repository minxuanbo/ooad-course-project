import { test, expect } from '@playwright/test'
import { openConfiguration } from './onboarding.fixture.mjs'

/** 应用详情直接提供日常配置入口。 */
test('TC-R19 从应用列表直接配置 API 和权限', async ({ page }) => {
  const state = await openConfiguration(page)
  await expect(page.getByRole('heading', { name: '应用配置', exact: true })).toBeVisible()
  await expect(page.getByRole('heading', { name: '文档系统', exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: '添加 API', exact: true })).toBeVisible()
  await page.getByRole('button', { name: '菜单与权限', exact: true }).click()
  await expect(page.getByRole('button', { name: '新增权限', exact: true })).toBeVisible()
  expect(state.writes).toEqual([])
  expect(state.unexpected).toEqual([])
})

/** 手工登记的路径在保存前只存在于草稿，且保留旧记录。 */
test('TC-R19 手工新增替代路由，停用旧接口并保存', async ({ page }) => {
  const state = await openConfiguration(page)
  const path = page.getByRole('textbox', { name: '路径模板', exact: true })
  const add = page.getByRole('button', { name: '添加 API', exact: true })
  const table = page.getByRole('table', { name: 'API 接口列表', exact: true })
  await path.fill('/documents?query=yes')
  await add.click()
  await expect(page.getByRole('alert')).toContainText('路径模板')
  await path.fill('/documents')
  await add.click()
  await expect(page.getByRole('alert')).toContainText('已存在')
  await expect(table.getByRole('row')).toHaveCount(2)

  await path.fill('/documents/v2')
  await add.click()
  await table.getByRole('checkbox', { name: '启用 GET /documents', exact: true }).uncheck()
  await expect(table.getByText('/documents/v2', { exact: true })).toBeVisible()
  expect(state.plan.apis).toEqual([{ method: 'GET', path: '/documents', enabled: true }])
  expect(state.writes).toEqual([])

  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect(page.getByText('应用配置已保存。', { exact: true })).toBeVisible()
  expect(state.writes[0].activate).toBe(false)
  expect(state.plan.apis).toEqual([
    { method: 'GET', path: '/documents', enabled: false },
    { method: 'GET', path: '/documents/v2', enabled: true },
  ])
  expect(state.plan).not.toHaveProperty('operations')
  expect(state.plan.permissions.find((item) => item.code === 'DOC_MENU').apiKeys).toEqual(['GET /documents'])
})

/** 预览及加入部分选中接口不产生服务器权限和资源变更。 */
test('TC-R19 OpenAPI 预览可选部分接口，保存后才写入', async ({ page }) => {
  const state = await openConfiguration(page)
  const baselineRoles = structuredClone(state.plan.roleGrants)
  await page.getByText('从 OpenAPI 导入', { exact: true }).click()
  await page.getByLabel('OpenAPI内容', { exact: true }).fill(JSON.stringify({
    openapi: '3.0.3',
    paths: {
      '/documents': { get: { operationId: 'listDocuments' } },
      '/documents/{id}': { get: { operationId: 'readDocument' } },
    },
  }))
  await page.getByRole('button', { name: '预览导入', exact: true }).click()
  await expect(page.getByRole('heading', { name: '导入预览', exact: true })).toBeVisible()
  await page.getByRole('checkbox', { name: 'GET /documents', exact: true }).uncheck()
  await page.getByRole('button', { name: '应用到草稿', exact: true }).click()
  expect(state.writes).toEqual([])
  expect(state.plan.apis).toHaveLength(1)
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect(page.getByText('应用配置已保存。', { exact: true })).toBeVisible()
  expect(state.plan.apis.map(({ path }) => path)).toEqual(['/documents', '/documents/{id}'])
  expect(state.plan.roleGrants).toEqual(baselineRoles)
  expect(state.previews).toHaveLength(1)
  expect(state.unexpected).toEqual([])
})

/** 导入与旧记录相同的路由时保留原状态，只有新增接口进入草稿。 */
test('TC-R19 空选不可导入，全选不会重复添加或启用已停用的接口', async ({ page }) => {
  const state = await openConfiguration(page)
  const existing = page.getByRole('checkbox', { name: '启用 GET /documents', exact: true })
  await existing.uncheck()
  await page.getByText('从 OpenAPI 导入', { exact: true }).click()
  await page.getByLabel('OpenAPI内容', { exact: true }).fill(JSON.stringify({
    openapi: '3.0.3',
    paths: { '/documents': { get: {} }, '/documents/{id}': { get: {} } },
  }))
  await page.getByRole('button', { name: '预览导入', exact: true }).click()
  const apply = page.getByRole('button', { name: '应用到草稿', exact: true })
  const routes = ['GET /documents', 'GET /documents/{id}'].map(name =>
    page.getByRole('checkbox', { name, exact: true }))
  for (const route of routes) await route.uncheck()
  await expect(apply).toBeDisabled()
  for (const route of routes) await route.check()
  await apply.click()
  await expect(existing).not.toBeChecked()
  expect(state.writes).toEqual([])
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect(page.getByText('应用配置已保存。', { exact: true })).toBeVisible()
  expect(state.plan.apis).toEqual([
    { method: 'GET', path: '/documents', enabled: false },
    { method: 'GET', path: '/documents/{id}', enabled: true },
  ])
  expect(state.unexpected).toEqual([])
})
