import { test, expect } from '@playwright/test'
import { run, login, api, nav, search } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

test('TC-R14 角色键盘流程、焦点约束及共享修改取消/持久化', async ({ page }) => {
  await login(page)
  await nav(page, '角色与权限')
  const opener = page.getByRole('button', { name: '新建角色', exact: true })
  await opener.focus()
  await page.keyboard.press('Enter')
  const dialog = page.getByRole('dialog')
  await expect(dialog.getByRole('button', { name: '关闭', exact: true })).toBeFocused()
  await page.keyboard.press('Escape')
  await expect(dialog).toBeHidden()
  await expect(opener).toBeFocused()
  await page.keyboard.press('Enter')
  await expect(dialog.getByRole('button', { name: '关闭', exact: true })).toBeFocused()
  await page.keyboard.press('Tab')
  await expect(dialog.getByLabel('角色编码')).toBeFocused()
  await page.keyboard.type('ui-e2e-' + run)
  await page.keyboard.press('Tab')
  await expect(dialog.getByLabel('角色名称')).toBeFocused()
  await page.keyboard.insertText('验收角色' + run)
  await expect(dialog.getByRole('combobox', { name: '角色类型', exact: true })).toHaveCount(0)
  await page.keyboard.press('Tab')
  await expect(dialog.getByRole('button', { name: '取消', exact: true })).toBeFocused()
  await page.keyboard.press('Tab')
  await expect(dialog.getByRole('button', { name: '保存', exact: true })).toBeFocused()
  await page.keyboard.press('Tab')
  await expect(dialog.getByRole('button', { name: '关闭', exact: true })).toBeFocused()
  await page.keyboard.press('Shift+Tab')
  const creation = page.waitForResponse((response) =>
    response.request().method() === 'POST' && new URL(response.url()).pathname === '/api/roles')
  const refreshedDirectory = page.waitForResponse((response) =>
    response.request().method() === 'GET' && new URL(response.url()).pathname === '/api/roles')
  await page.keyboard.press('Enter')
  expect((await creation).status()).toBe(201)
  expect((await refreshedDirectory).status()).toBe(200)
  await expect(dialog).toBeHidden()
  await expect(opener).toBeEnabled()
  await search(page, '搜索角色', 'ui-e2e-' + run)
  await page.getByRole('button', { name: '编辑' }).click()
  await dialog.getByLabel('角色名称').fill('取消的名称')
  await dialog.getByRole('button', { name: '保存', exact: true }).click()
  await expect(dialog.getByRole('alert')).toContainText('共享配置')
  await page.keyboard.press('Escape')
  await expect(page.locator('tbody')).toContainText('验收角色' + run)
  await page.getByRole('button', { name: '编辑' }).click()
  await dialog.getByLabel('角色名称').fill('已更新' + run)
  await dialog.getByLabel('启用角色').uncheck()
  await dialog.getByRole('button', { name: '保存', exact: true }).click()
  await dialog.getByRole('button', { name: '确认保存共享配置' }).click()
  await expect(dialog).toBeHidden()
  await expect(opener).toBeEnabled()
  await page.reload()
  await search(page, '搜索角色', 'ui-e2e-' + run)
  await expect(page.locator('tbody')).toContainText('已更新' + run)
  await expect(page.locator('tbody')).toContainText('停用')
})

/** 从角色定义到两个部门的节点配置，全程使用正式 Vue 及真实后端。 */
test('TC-R14 一个共享角色可配置给两个部门并独立移除', async ({ page }) => {
  await login(page)
  await nav(page, '角色与权限')
  await page.getByRole('button', { name: '新建角色', exact: true }).click()
  const form = page.getByRole('dialog', { name: '新建空权限角色', exact: true })
  const code = 'ui-reusable-role-' + run
  const name = '共享角色' + run
  await form.getByLabel('角色编码', { exact: true }).fill(code)
  await form.getByLabel('角色名称', { exact: true }).fill(name)
  await form.getByRole('button', { name: '保存', exact: true }).click()
  await expect(form).toBeHidden()
  const role = (await api(page, '/roles?' + new URLSearchParams({ q: code }))).items[0]
  expect(role).toMatchObject({ code, type: 'GLOBAL_CUSTOM', ownerDepartmentId: null })

  await nav(page, '部门管理')
  for (const department of ['工程部', '财务部']) {
    const drawer = await openPolicy(page, department)
    await drawer.getByRole('button', { name: '选择已有角色', exact: true }).click()
    await searchPolicy(drawer, code)
    const row = drawer.getByRole('row').filter({ hasText: code })
    await row.getByRole('button', { name: '设为可用', exact: true }).click()
    await expect(row).toHaveCount(0)
    await drawer.getByRole('button', { name: '返回可用角色', exact: true }).click()
    await expect(row).toContainText(name)
    await drawer.getByRole('button', { name: '关闭', exact: true }).click()
  }
  const visibleRoles = async (department) =>
    (await api(page, '/roles?' + new URLSearchParams({
      q: code, availableToDepartmentId: department,
    }))).items.map((item) => item.id)
  expect(await visibleRoles('2')).toEqual([role.id])
  expect(await visibleRoles('4')).toEqual([role.id])
  expect(await visibleRoles('3')).toEqual([])

  const drawer = await openPolicy(page, '工程部')
  await searchPolicy(drawer, code)
  const row = drawer.getByRole('row').filter({ hasText: code })
  await row.getByRole('button', { name: '配置权限', exact: true }).click()
  const permissions = page.getByRole('dialog', { name: name + ' · 权限配置', exact: true })
  const selected = (await api(page, '/permissions/tree')).find((item) => item.code === 'rbac.users.read')
  expect(selected).toBeDefined()
  await permissions.getByRole('checkbox', { name: new RegExp(selected.name) }).setChecked(true)
  await permissions.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await permissions.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
  await expect(permissions).toBeHidden()
  expect((await api(page, `/roles/${role.id}/permissions`)).ids).toEqual([selected.id])
  await row.getByRole('button', { name: '移除可用关系', exact: true }).click()
  await expect(row).toHaveCount(0)
  expect(await visibleRoles('2')).toEqual([])
  expect(await visibleRoles('4')).toEqual([role.id])
})

/** 从目标节点打开可用角色抽屉。 */
async function openPolicy(page, department) {
  await page.getByRole('list', { name: '部门目录节点' }).getByText(department, { exact: true }).click()
  await page.getByRole('region', { name: department, exact: true })
    .getByRole('button', { name: '部门角色', exact: true }).click()
  return page.getByRole('dialog', { name: department + ' · 可用角色', exact: true })
}

/** 从抽屉查询共享角色，具体行断言等待对应分页结果。 */
async function searchPolicy(drawer, code) {
  const input = drawer.getByLabel('搜索角色', { exact: true })
  await expect(drawer.getByRole('button', { name: '查询', exact: true })).toBeEnabled()
  await input.fill(code)
  await input.press('Enter')
  await expect(drawer.getByRole('row').filter({ hasText: code })).toBeVisible()
}
