import { test, expect } from '@playwright/test'
import { openConfiguration } from './application-configuration.fixture.mjs'

async function submitNewRole(page) {
  await page.getByRole('button', { name: '新增角色', exact: true }).click()
  const form = page.getByRole('dialog', { name: '新增角色', exact: true })
  await form.getByLabel('角色编码', { exact: true }).fill('document-reader')
  await form.getByLabel('角色名称', { exact: true }).fill('文档查阅员')
  await form.getByRole('button', { name: '保存角色', exact: true }).click()
  return form
}

/** 页面内建立空权限角色，继续编辑原应用且保留同一份配置草稿。 */
test('TC-R19 应用内新增角色后保留草稿并显式授予该应用权限', async ({ page }) => {
  const state = await openConfiguration(page)
  const save = page.getByRole('button', { name: '保存配置', exact: true })
  const roleTab = page.getByRole('button', { name: '角色授权', exact: true })
  const loginGrant = page.getByRole('checkbox', { name: '登录应用（LOGIN）', exact: true })
  const readGrant = page.getByRole('checkbox', { name: '查询文档（DOC_READ）', exact: true })

  await page.getByLabel('路径模板', { exact: true }).fill('/documents/export')
  await page.getByRole('button', { name: '添加 API', exact: true }).click()
  await roleTab.click()
  await readGrant.uncheck()
  const form = await submitNewRole(page)
  await expect(form).toHaveCount(0)
  await expect(page.getByRole('combobox', { name: /当前配置角色/ })).toHaveValue('4')
  await expect(page).toHaveURL(/\/applications\/2\/configuration$/)
  await expect(loginGrant).not.toBeChecked()
  await expect(readGrant).not.toBeChecked()
  expect(state.roleCreates).toEqual([{ code: 'document-reader', name: '文档查阅员' }])
  expect(state.plan.roleGrants.find((grant) => grant.roleId === 4)?.permissionCodes).toEqual([])
  expect(state.writes).toEqual([])

  await loginGrant.check()
  await page.getByRole('button', { name: 'API 接口', exact: true }).click()
  await expect(page.getByRole('table', { name: 'API 接口列表' })).toContainText('/documents/export')
  await save.click()
  await expect(page.locator('#notice')).toHaveText('应用配置已保存。')
  expect(state.writes).toHaveLength(1)
  expect(state.writes[0]).toMatchObject({
    plan: {
      baseFingerprint: '1'.repeat(64),
      roleGrants: [
        { roleId: 3, permissionCodes: ['LOGIN', 'DOC_MENU'] },
        { roleId: 4, permissionCodes: ['LOGIN'] },
      ],
    },
  })
  expect(state.plan.apis).toContainEqual({ method: 'GET', path: '/documents/export', enabled: true })
  expect(state.unexpected).toEqual([])
  expect(state.errors).toEqual([])
})

/** 已有角色选权资格不授予新增角色资格。 */
test('TC-R19 无角色新增资格时仍可编辑已有角色授权', async ({ page }) => {
  const state = await openConfiguration(page, 'no-role-create')
  await page.getByRole('button', { name: '角色授权', exact: true }).click()
  const existing = page.getByRole('checkbox', { name: '查询文档（DOC_READ）', exact: true })
  await expect(existing).toBeEnabled()
  const create = page.getByRole('button', { name: '新增角色', exact: true })
  await expect(create).toHaveCount(0)

  await existing.uncheck()
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect(page.locator('#notice')).toHaveText('应用配置已保存。')
  expect(state.roleCreates).toEqual([])
  expect(state.plan.roleGrants).toEqual([{ roleId: 3, permissionCodes: ['LOGIN', 'DOC_MENU'] }])
  expect(state.unexpected).toEqual([])
})

/** 角色已经建立，读取失败时保留配置草稿并只重试读取。 */
test('TC-R19 新增角色后读取失败可重试并保留配置草稿', async ({ page }) => {
  const state = await openConfiguration(page, 'role-reload-failure')
  const save = page.getByRole('button', { name: '保存配置', exact: true })
  await page.getByLabel('路径模板', { exact: true }).fill('/documents/export')
  await page.getByRole('button', { name: '添加 API', exact: true }).click()
  await page.getByRole('button', { name: '角色授权', exact: true }).click()
  await submitNewRole(page)
  const retry = page.getByRole('button', { name: '重新读取角色', exact: true })
  await expect(retry).toBeEnabled()
  await expect(save).toBeDisabled()
  expect(state.roleReadFailures).toBe(1)
  expect(state.roleCreates).toHaveLength(1)
  expect(state.writes).toEqual([])

  await retry.click()
  await expect(page.getByRole('combobox', { name: /当前配置角色/ })).toHaveValue('4')
  await expect(retry).toHaveCount(0)
  await page.getByRole('button', { name: 'API 接口', exact: true }).click()
  await expect(page.getByRole('table', { name: 'API 接口列表' })).toContainText('/documents/export')
  await expect(save).toBeEnabled()
  expect(state.roleCreates).toHaveLength(1)
  expect(state.writes).toEqual([])
  expect(state.unexpected).toEqual([])
})

/** 新角色和已有配置的并发变化分别处理，旧草稿仍受版本校验保护。 */
test('TC-R19 新增角色期间的其他配置变化保留草稿并阻止旧配置保存', async ({ page }) => {
  const state = await openConfiguration(page, 'role-create-conflict')
  const save = page.getByRole('button', { name: '保存配置', exact: true })
  const entry = page.getByText('/local-draft', { exact: true })
  await page.getByLabel('路径模板', { exact: true }).fill('/local-draft')
  await page.getByRole('button', { name: '添加 API' }).click()
  await page.getByRole('button', { name: '角色授权', exact: true }).click()
  await submitNewRole(page)
  await expect(page.getByRole('alert')).toContainText('配置已变化')
  await expect(save).toBeDisabled()

  await page.getByRole('button', { name: 'API 接口' }).click()
  await expect(entry).toBeVisible()
  expect(state.plan.entryUrl).toBe('https://remote.example.com')
  expect(state.roleCreates).toHaveLength(1)
  expect(state.writes).toEqual([])
  expect(state.unexpected).toEqual([])
})

// 后端已登记登录资格，不要求先配置业务接口或完成诊断。
test('TC-R19 新应用可单独授予登录资格，启停与应用资料由列表维护', async ({ page }) => {
  const state = await openConfiguration(page, 'new')
  const nav = page.getByRole('navigation', { name: '应用配置' })
  await expect(nav.getByRole('button')).toHaveText(['API 接口', '菜单与权限', '角色授权'])
  await expect(page.getByRole('button', { name: /停用应用|启用应用|开始诊断/ })).toHaveCount(0)
  await expect(page.getByLabel(/应用地址|诊断账号|诊断密码/)).toHaveCount(0)
  await nav.getByText('菜单与权限').click()
  await expect(page.getByLabel('权限编码')).toHaveValue('LOGIN')
  await expect(page.getByLabel('权限编码')).toBeDisabled()
  await expect(page.getByLabel(/上级菜单|独立登录资格|启用权限/)).toHaveCount(0)
  await nav.getByText('角色授权').click()
  const grant = page.getByRole('checkbox', { name: '登录应用（LOGIN）', exact: true })
  await expect(grant).not.toBeChecked()
  await grant.check()
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect(page.locator('#notice')).toHaveText('应用配置已保存。')
  expect(state.plan.roleGrants).toEqual([{ roleId: 3, permissionCodes: ['LOGIN'] }])
  expect(Object.keys(state.writes[0])).toEqual(['plan'])
  expect(state.system.enabled).toBe(true)
  expect(state.unexpected).toEqual([])
})

/** 应用已启用但尚未登记接口时，菜单与按钮可以独立保存。 */
test('TC-R19 无接口的应用按权限类型提示映射要求', async ({ page }) => {
  const state = await openConfiguration(page, 'new')
  await page.getByRole('button', { name: '菜单与权限', exact: true }).click()
  await page.getByRole('button', { name: '新增权限', exact: true }).click()
  const type = page.getByRole('combobox', { name: '权限类型', exact: true })
  await expect(page.getByText(/菜单和按钮可以先保存/)).toBeVisible()
  await type.selectOption('API')
  await expect(page.getByText(/启用接口权限需要/)).toBeVisible()
  await type.selectOption('MENU')
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect(page.locator('#notice')).toHaveText('应用配置已保存。')
  expect(state.plan.apis).toEqual([])
  expect(state.plan.permissions).toContainEqual(expect.objectContaining({ type: 'MENU', apiKeys: [], name: '新增权限' }))
  expect(state.system.enabled).toBe(true)
})

/** 并发修改导致 409 后保留草稿，禁止再次提交旧版本。 */
test('TC-R19 冲突保留未提交的配置并禁用再次保存', async ({ page }) => {
  const state = await openConfiguration(page, 'stale')
  const entry = page.getByText('/local-draft', { exact: true })
  const save = page.getByRole('button', { name: '保存配置', exact: true })
  await page.getByLabel('路径模板', { exact: true }).fill('/local-draft')
  await page.getByRole('button', { name: '添加 API' }).click()
  await save.click()
  await expect(page.getByRole('alert')).toContainText('配置已变化')
  await expect(entry).toBeVisible()
  await expect(save).toBeDisabled()
  expect(state.writes).toHaveLength(1)
  expect(state.plan.apis).toHaveLength(1)
  expect(state.errors).toEqual([])
})

/** 同一配置路由切换应用时，仍需确认是否丢弃原应用的草稿。 */
test('TC-R19 切换应用前可保留或丢弃原应用的草稿', async ({ page }) => {
  const state = await openConfiguration(page)
  const entry = page.getByText('/local-draft', { exact: true })
  await page.getByLabel('路径模板', { exact: true }).fill('/local-draft')
  await page.getByRole('button', { name: '添加 API' }).click()
  const selectReports = () => page.evaluate(() => {
    const router = document.querySelector('#app').__vue_app__.config.globalProperties.$router
    return router.push('/applications/3/configuration').then(() => undefined)
  })

  page.once('dialog', (dialog) => dialog.dismiss())
  await selectReports()
  await expect(page).toHaveURL(/\/applications\/2\/configuration$/)
  await expect(entry).toBeVisible()

  page.once('dialog', (dialog) => dialog.accept())
  await selectReports()
  await expect(page.getByRole('heading', { name: '报表系统', exact: true })).toBeVisible()
  await expect(entry).toHaveCount(0)
  expect(state.writes).toEqual([])
  expect(state.unexpected).toEqual([])
})

/** 身份权限刷新失败时保留已有保存结果，同时关闭旧权限入口。 */
test('TC-R19 已保存的配置在身份权限刷新失败后仍生效', async ({ page }) => {
  const state = await openConfiguration(page, 'refresh-failure')
  await page.getByLabel('路径模板', { exact: true }).fill('/local-draft')
  await page.getByRole('button', { name: '添加 API' }).click()
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect(page.locator('#notice')).toContainText('配置已保存。身份权限刷新失败')
  await expect(page.getByRole('button', { name: '保存配置', exact: true })).toHaveCount(0)
  expect(state.plan.apis.at(-1).path).toBe('/local-draft')
  expect(state.writes).toHaveLength(1)
  expect(state.errors).toEqual([])
})

/** 新旧配置入口都应按路由登记，桌面上并排的两个下拉框必须对齐。 */
test('TC-R19 仅按路由配置权限且类型与上级菜单对齐', async ({ page }) => {
  const state = await openConfiguration(page)
  await expect.soft(page.getByLabel(/操作标识/)).toHaveCount(0)
  await page.getByLabel('路径模板', { exact: true }).fill('/reports')
  await page.getByRole('button', { name: '添加 API' }).click()
  await page.getByRole('button', { name: '菜单与权限', exact: true }).click()
  await page.locator('.permission-choice').filter({ hasText: '文档管理' }).click()
  const fields = page.locator('.permission-form .configuration-fields select')
  await expect(fields).toHaveCount(2)
  const positions = await fields.evaluateAll(items => items.map(item => item.getBoundingClientRect().top))
  expect.soft(Math.abs(positions[0] - positions[1])).toBeLessThan(1)
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect.poll(() => state.writes.length).toBe(1)
  expect(state.writes[0].plan).not.toHaveProperty('operations')
})

/** 未登记登录项的历史快照不能由客户端自行补造资格。 */
test('TC-R19 未配置登录资格时允许查看历史配置并关闭写入口', async ({ page }) => {
  const state = await openConfiguration(page, 'unregistered')
  await expect(page.getByText('该应用尚未登记登录资格，配置仅供查看。')).toBeVisible()
  await expect(page.getByRole('button', { name: '保存配置' })).toHaveCount(0)
  await page.getByRole('button', { name: '角色授权' }).click()
  await expect(page.getByRole('checkbox', { name: /登录应用/ })).toBeDisabled()
  expect(state.writes).toEqual([])
})
