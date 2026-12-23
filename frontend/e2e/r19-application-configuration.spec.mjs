import { expect, test } from '@playwright/test'
import { api, login, nav, run, search } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

/** 真实角色目录刷新必须接续应用草稿，并在用户明确保存后才授予新角色权限。 */
test('TC-R19 应用配置内新建角色并继续保存原草稿', async ({ page }) => {
  const roleCode = 'ui-task3-role-' + run
  const roleName = '验收应用查阅员' + run
  const apiPath = '/api/ui-role-catalog'
  const button = name => page.getByRole('button', { name, exact: true })

  await login(page)
  await nav(page, '应用管理')
  await button('新增应用').click()
  const applicationDialog = page.getByRole('dialog')
  await applicationDialog.getByLabel('系统编码', { exact: true }).fill('ui-task3-role-app-' + run)
  await applicationDialog.getByLabel('系统名称', { exact: true }).fill('角色配置验收' + run)
  await applicationDialog.getByRole('button', { name: '保存', exact: true }).click()
  await expect(page).toHaveURL(/\/applications$/)
  const row = page.getByRole('row').filter({ hasText: 'ui-task3-role-app-' + run })
  await expect(row).toContainText('已启用')
  await row.getByRole('button', { name: '配置应用', exact: true }).click()
  await expect(page).toHaveURL(/\/applications\/\d+\/configuration$/)
  const applicationId = new URL(page.url()).pathname.split('/')[2]
  const prefix = '/systems/' + applicationId + '/configuration'
  const initial = await api(page, prefix)

  await page.getByLabel('路径模板', { exact: true }).fill(apiPath)
  await button('添加 API').click()
  await button('角色授权').click()
  await button('新增角色').click()
  const dialog = page.getByRole('dialog', { name: '新增角色', exact: true })
  await dialog.getByLabel('角色编码', { exact: true }).fill(roleCode)
  await dialog.getByLabel('角色名称', { exact: true }).fill(roleName)
  await dialog.getByRole('button', { name: '保存角色', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  const selected = page.getByRole('combobox', { name: '当前配置角色' })
  await expect(selected.locator('option:checked')).toHaveText(roleName + ' · ' + roleCode)

  const refreshed = await api(page, prefix)
  const role = refreshed.roles.find(item => item.code === roleCode)
  expect(role).toMatchObject({ name: roleName, type: 'GLOBAL_CUSTOM', enabled: true })
  expect(refreshed.plan.baseFingerprint).not.toBe(initial.plan.baseFingerprint)
  expect(refreshed.plan.apis).toEqual([])
  expect(refreshed.plan.roleGrants.find(item => item.roleId === role.id)?.permissionCodes).toEqual([])

  const grant = page.getByRole('checkbox', { name: '登录应用（LOGIN）', exact: true })
  await expect(grant).not.toBeChecked()
  await grant.check()
  await button('保存配置').click()
  await expect(page.locator('#notice')).toHaveText('应用配置已保存。')
  const saved = await api(page, prefix)
  expect(saved.system).toMatchObject({ enabled: true })
  expect(saved.plan.apis).toEqual([{ method: 'GET', path: apiPath, enabled: true }])
  expect(saved.plan.roleGrants.find(item => item.roleId === role.id)?.permissionCodes).toEqual(['LOGIN'])

  await button('返回应用管理').click()
  await search(page, '搜索应用', 'ui-task3-role-app-' + run)
  await row.getByRole('button', { name: '停用', exact: true }).click()
  await button('确认停用').click()
  await expect(row).toContainText('已停用')
  const stopped = await api(page, prefix)
  expect(stopped.system).toMatchObject({ enabled: false })
  expect(stopped.plan.roleGrants.find(item => item.roleId === role.id)?.permissionCodes).toEqual(['LOGIN'])
})
