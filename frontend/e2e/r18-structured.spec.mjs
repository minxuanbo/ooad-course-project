import { expect, test } from '@playwright/test'
import { api, login, nav, run } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

/** 新应用可直接配置 API，手工登记和导入都先形成待保存的变更。 */
test('TC-R18 登记后直接配置并保存手工和导入的 API', async ({ page }) => {
  const code = 'ui-task3-' + run
  const name = '示例业务应用' + run
  const manualPath = '/api/ui-items/{id}'
  const importedPath = '/api/ui-reports'
  const calls = []
  page.on('request', (request) => {
    const path = new URL(request.url()).pathname
    if (path.includes('/onboarding/')) calls.push(path)
  })
  await login(page)
  await nav(page, '应用管理')
  await page.getByRole('button', { name: '新增应用', exact: true }).click()
  const form = page.getByRole('dialog')
  await form.getByLabel('系统编码', { exact: true }).fill(code)
  await form.getByLabel('系统名称', { exact: true }).fill(name)
  await form.getByRole('button', { name: '保存', exact: true }).click()
  await expect(page).toHaveURL(/\/applications\/\d+\/onboarding$/)
  await expect(page.getByRole('heading', { name: '应用配置', level: 1 })).toBeVisible()
  await expect(page.getByText('不可登录', { exact: true })).toBeVisible()
  const applicationId = new URL(page.url()).pathname.split('/')[2]
  const prefix = '/systems/' + applicationId + '/onboarding'
  await page.getByLabel('路径模板', { exact: true }).fill(manualPath)
  await page.getByRole('button', { name: '添加 API', exact: true }).click()
  await page.getByText('从 OpenAPI 导入', { exact: true }).click()
  await page.getByLabel('OpenAPI内容', { exact: true }).fill(JSON.stringify({
    openapi: '3.0.3',
    info: { title: name, version: '1.0.0' },
    paths: {
      [importedPath]: {
        get: { operationId: 'listReports', responses: { 200: { description: 'OK' } } },
      },
    },
  }))
  await page.getByRole('button', { name: '预览导入', exact: true }).click()
  await page.getByRole('checkbox', { name: /listReports/ }).setChecked(true)
  const before = await api(page, prefix)
  expect(before.plan.apis).toEqual([])
  await page.getByRole('button', { name: '应用到草稿', exact: true }).click()
  expect((await api(page, prefix)).plan.apis).toEqual([])

  const saved = page.waitForResponse((response) =>
    response.request().method() === 'POST' &&
    new URL(response.url()).pathname === '/api' + prefix + '/complete',
  )
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  expect((await saved).status()).toBe(200)
  const current = await api(page, prefix)
  expect(current.system).toMatchObject({ code, enabled: true, connectionStatus: 'PENDING' })
  expect(current.plan.apis.map(({ path }) => path).sort()).toEqual([manualPath, importedPath].sort())
  expect(current.plan.operations).toEqual([
    expect.objectContaining({ operationId: 'listReports', method: 'GET', path: importedPath }),
  ])
  expect(current.plan.roleGrants.flatMap(({ permissionCodes }) => permissionCodes)).toEqual([])
  expect(calls.some((path) => path.endsWith('/check'))).toBe(false)
})
