import { test, expect } from '@playwright/test'
import { openConfiguration } from './onboarding.fixture.mjs'

async function submitNewRole(page) {
  await page.getByRole('button', { name: '新增角色', exact: true }).click()
  const form = page.getByRole('dialog', { name: '新增角色', exact: true })
  await form.getByLabel('角色编码', { exact: true }).fill('document-reader')
  await form.getByLabel('角色名称', { exact: true }).fill('文档查阅员')
  await form.getByRole('button', { name: '保存角色', exact: true }).click()
  return form
}

/** 页面内建立空权限角色，继续编辑原应用且保留同一份配置草稿。 */
test('TC-R20 应用内新增角色后保留草稿并显式授予该应用权限', async ({ page }) => {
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
  await expect(page).toHaveURL(/\/applications\/2\/onboarding$/)
  await expect(loginGrant).not.toBeChecked()
  await expect(readGrant).not.toBeChecked()
  expect(state.roleCreates).toEqual([{ code: 'document-reader', name: '文档查阅员', type: 'GLOBAL_CUSTOM' }])
  expect(state.plan.roleGrants.find((grant) => grant.roleId === 4)?.permissionCodes).toEqual([])
  expect(state.writes).toEqual([])

  await loginGrant.check()
  await page.getByRole('button', { name: 'API 接口', exact: true }).click()
  await expect(page.getByRole('table', { name: 'API 接口列表' })).toContainText('/documents/export')
  await save.click()
  await expect(page.locator('#notice')).toHaveText('应用配置已保存。')
  expect(state.writes).toHaveLength(1)
  expect(state.writes[0]).toMatchObject({
    activate: false,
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
test('TC-R20 无角色新增资格时仍可编辑已有角色授权', async ({ page }) => {
  const state = await openConfiguration(page, 'no-role-create')
  await page.getByRole('button', { name: '角色授权', exact: true }).click()
  const existing = page.getByRole('checkbox', { name: '查询文档（DOC_READ）', exact: true })
  await expect(existing).toBeEnabled()
  const create = page.getByRole('button', { name: '新增角色', exact: true })
  await expect(create).toBeDisabled()

  await existing.uncheck()
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect(page.locator('#notice')).toHaveText('应用配置已保存。')
  expect(state.roleCreates).toEqual([])
  expect(state.plan.roleGrants).toEqual([{ roleId: 3, permissionCodes: ['LOGIN', 'DOC_MENU'] }])
  expect(state.unexpected).toEqual([])
})

/** 角色已经建立，读取失败时保留配置草稿并只重试读取。 */
test('TC-R20 新增角色后读取失败可重试并保留配置草稿', async ({ page }) => {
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
test('TC-R20 新增角色期间的其他配置变化保留草稿并阻止旧配置保存', async ({ page }) => {
  const state = await openConfiguration(page, 'role-create-conflict')
  const save = page.getByRole('button', { name: '保存配置', exact: true })
  const loginTab = page.getByRole('button', { name: '登录设置', exact: true })
  const entry = page.getByLabel('应用地址（可选）', { exact: true })
  await loginTab.click()
  await entry.fill('https://draft.example.com')
  await page.getByRole('button', { name: '角色授权', exact: true }).click()
  await submitNewRole(page)
  await expect(page.getByRole('alert')).toContainText('配置已变化')
  await expect(save).toBeDisabled()

  await loginTab.click()
  await expect(entry).toHaveValue('https://draft.example.com')
  expect(state.plan.entryUrl).toBe('https://remote.example.com')
  expect(state.roleCreates).toHaveLength(1)
  expect(state.writes).toEqual([])
  expect(state.unexpected).toEqual([])
})

/** 保存和开放是显式操作，关闭登录时保留已配置的权限。 */
test('TC-R20 新应用保存、开放和关闭登录均独立于接入诊断', async ({ page }) => {
  const state = await openConfiguration(page, 'new')
  const login = page.getByRole('button', { name: '登录设置', exact: true })
  const save = page.getByRole('button', { name: '保存配置', exact: true })
  const open = page.getByRole('button', { name: '开放登录', exact: true })
  const close = page.getByRole('button', { name: '关闭登录', exact: true })
  const notice = page.locator('#notice')

  await login.click()
  await expect(open).toBeDisabled()
  await expect(page.getByText('可选接入诊断', { exact: true })).toHaveCount(0)
  await save.click()
  await expect(notice).toHaveText('应用配置已保存。')
  expect(state.plan.roleGrants).toEqual([{ roleId: 3, permissionCodes: [] }])
  expect(state.system.connectionStatus).toBe('PENDING')
  await expect(open).toBeDisabled()
  await expect(page.getByText('请先给至少一个启用的角色授予登录资格并保存。')).toBeVisible()

  await page.getByRole('button', { name: '角色授权', exact: true }).click()
  const grant = page.getByRole('checkbox', { name: '登录应用（LOGIN）', exact: true })
  await expect(grant).not.toBeChecked()
  await grant.check()
  await login.click()
  await expect(open).toBeDisabled()
  await save.click()
  await expect(open).toBeEnabled()
  await open.click()
  await expect(notice).toHaveText('应用登录已开放。')
  await expect(close).toBeEnabled()
  expect(state.system.connectionStatus).toBe('CONNECTED')

  await close.click()
  await expect(notice).toHaveText('应用登录已关闭。')
  await expect(open).toBeEnabled()
  expect(state.system.connectionStatus).toBe('PENDING')
  expect(state.writes.map(({ activate }) => activate)).toEqual([false, false, true])
  expect(state.statuses).toEqual([{ connectionStatus: 'PENDING' }])
  expect(state.plan.roleGrants).toEqual([{ roleId: 3, permissionCodes: ['LOGIN'] }])
  expect(state.checks).toEqual([])
  expect(state.errors).toEqual([])
  expect(state.unexpected).toEqual([])
})

/** 已移除的应用可先关闭原登录设置，恢复应用后仍需单独开放登录。 */
test('TC-R20 已移除的应用保留关闭登录操作', async ({ page }) => {
  const state = await openConfiguration(page, 'removed-connected')
  await page.getByRole('button', { name: '登录设置', exact: true }).click()
  await expect(page.getByText('应用已停用', { exact: true })).toBeVisible()
  await page.getByRole('button', { name: '关闭登录', exact: true }).click()
  await expect(page.locator('#notice')).toHaveText('应用登录已关闭。')
  await expect(page.getByRole('button', { name: '开放登录', exact: true })).toBeDisabled()
  expect(state.statuses).toEqual([{ connectionStatus: 'PENDING' }])
  expect(state.system).toMatchObject({ enabled: false, connectionStatus: 'PENDING' })
  expect(state.writes).toEqual([])
  expect(state.unexpected).toEqual([])
})

/** 诊断凭据仅发送一次，清空输入框且不进入后续请求或浏览器存储。 */
test('TC-R20 手动诊断清空凭据，保存配置时不复检', async ({ page }) => {
  const state = await openConfiguration(page)
  await page.getByRole('button', { name: '登录设置', exact: true }).click()
  await page.getByText('可选接入诊断', { exact: true }).click()
  const account = page.getByLabel('诊断账号', { exact: true })
  const password = page.getByLabel('诊断密码', { exact: true })
  const diagnose = page.getByRole('button', { name: '开始诊断', exact: true })
  await account.fill('fixture-probe')
  await diagnose.click()
  await expect(page.getByRole('alert')).toContainText('诊断账号和密码请同时填写')
  expect(state.checks).toEqual([])

  await password.fill('fixture-probe-secret')
  await diagnose.click()
  await expect(page.getByText('未开放应用按预期拒绝登录', { exact: false })).toBeVisible()
  await expect(account).toHaveValue('')
  await expect(password).toHaveValue('')
  expect(state.checks).toHaveLength(1)
  expect(state.checks[0]).toMatchObject({ testAccount: 'fixture-probe', testPassword: 'fixture-probe-secret' })

  await page.getByLabel('应用地址（可选）', { exact: true }).fill('https://docs.example.com')
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect(page.locator('#notice')).toHaveText('应用配置已保存。')
  expect(state.checks).toHaveLength(1)
  expect(state.writes).toHaveLength(1)
  expect(JSON.stringify(state.writes)).not.toContain('fixture-probe')
  const storage = await page.evaluate(() => JSON.stringify({ ...localStorage, ...sessionStorage }))
  expect(storage).not.toContain('fixture-probe')
})

/** 并发修改导致 409 后保留草稿，禁止再次提交旧版本。 */
test('TC-R20 冲突保留未提交的配置并禁用再次保存', async ({ page }) => {
  const state = await openConfiguration(page, 'stale')
  await page.getByRole('button', { name: '登录设置', exact: true }).click()
  const entry = page.getByLabel('应用地址（可选）', { exact: true })
  const save = page.getByRole('button', { name: '保存配置', exact: true })
  await entry.fill('https://docs.example.com')
  await save.click()
  await expect(page.getByRole('alert')).toContainText('配置已变化')
  await expect(entry).toHaveValue('https://docs.example.com')
  await expect(save).toBeDisabled()
  await expect(page.getByRole('button', { name: '开放登录', exact: true })).toBeDisabled()
  expect(state.writes).toHaveLength(1)
  expect(state.plan.entryUrl).toBeNull()
  expect(state.errors).toEqual([])
})

/** 同一配置路由切换应用时，仍需确认是否丢弃原应用的草稿。 */
test('TC-R20 切换应用前可保留或丢弃原应用的草稿', async ({ page }) => {
  const state = await openConfiguration(page)
  await page.getByRole('button', { name: '登录设置', exact: true }).click()
  const entry = page.getByLabel('应用地址（可选）', { exact: true })
  await entry.fill('https://docs.example.com')
  const selectReports = () => page.evaluate(() => {
    const router = document.querySelector('#app').__vue_app__.config.globalProperties.$router
    return router.push('/applications/3/onboarding').then(() => undefined)
  })

  page.once('dialog', (dialog) => dialog.dismiss())
  await selectReports()
  await expect(page).toHaveURL(/\/applications\/2\/onboarding$/)
  await expect(entry).toHaveValue('https://docs.example.com')

  page.once('dialog', (dialog) => dialog.accept())
  await selectReports()
  await expect(page.getByRole('heading', { name: '报表系统', exact: true })).toBeVisible()
  await page.getByRole('button', { name: '登录设置', exact: true }).click()
  await expect(entry).toHaveValue('')
  expect(state.writes).toEqual([])
  expect(state.unexpected).toEqual([])
})

/** 身份权限刷新失败时保留已有保存结果，同时关闭旧权限入口。 */
test('TC-R20 已保存的配置在身份权限刷新失败后仍生效', async ({ page }) => {
  const state = await openConfiguration(page, 'refresh-failure')
  await page.getByRole('button', { name: '登录设置', exact: true }).click()
  await page.getByLabel('应用地址（可选）', { exact: true }).fill('https://docs.example.com')
  await page.getByRole('button', { name: '保存配置', exact: true }).click()
  await expect(page.locator('#notice')).toContainText('配置已保存。身份权限刷新失败')
  await expect(page.getByRole('button', { name: '保存配置', exact: true })).toHaveCount(0)
  expect(state.plan.entryUrl).toBe('https://docs.example.com')
  expect(state.writes).toHaveLength(1)
  expect(state.checks).toEqual([])
  expect(state.errors).toEqual([])
})
