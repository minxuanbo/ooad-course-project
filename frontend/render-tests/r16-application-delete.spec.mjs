import { test, expect } from '@playwright/test'
import { setup } from './applications.fixture.mjs'

const application = { id: 2, name: '待删除应用', code: 'demo', enabled: true }

/** 停用与删除分别授权，低级别账号不能通过直接获得路由绕开保护。 */
for (const mode of ['admin', 'rename']) {
  test('TC-R16 缺少删除权限或五级资格时隐藏删除操作 ' + mode, async ({ page }) => {
    const state = await setup(page, mode)
    state.rows.push(application)
    await page.getByRole('navigation').getByRole('link', { name: '应用管理' }).click()
    const row = page.getByRole('row').filter({ hasText: application.name })
    await expect(row.getByRole('button', { name: '停用' })).toBeVisible()
    await expect(row.getByRole('button', { name: '删除' })).toHaveCount(0)
  })
}

test('TC-R16 保护本系统，取消不写入，拒绝显示原因，成功删除后重读', async ({ page }) => {
  const state = await setup(page, 'delete')
  state.rows.push(application)
  let writes = 0
  await page.route('**/api/systems/2/registration', route => {
    expect(route.request().method()).toBe('DELETE')
    if (++writes === 1) return route.fulfill({
      status: 409, json: { code: 'IN_USE', message: '应用仍有角色授权，请先撤销授权。' },
    })
    state.rows.pop()
    return route.fulfill({ status: 204 })
  })
  await page.getByRole('navigation').getByRole('link', { name: '应用管理' }).click()
  const row = page.getByRole('row').filter({ hasText: application.name })
  const remove = row.getByRole('button', { name: '删除', exact: true })
  await expect(remove).toBeVisible()
  await expect(row.getByRole('button', { name: '停用' })).toHaveCount(0)
  await expect(page.getByRole('row').filter({ hasText: 'rbac' }).getByRole('button', { name: '删除' })).toHaveCount(0)
  await remove.click()
  const dialog = page.getByRole('dialog', { name: '删除应用' })
  await expect(dialog).toContainText(application.code)
  await dialog.getByRole('button', { name: '取消' }).click()
  expect(writes).toBe(0)
  await remove.click()
  await dialog.getByRole('button', { name: '确认删除' }).click()
  await expect(dialog.getByRole('alert')).toContainText('请先撤销授权')
  await dialog.getByRole('button', { name: '确认删除' }).click()
  await expect(dialog).toBeHidden()
  await expect(row).toHaveCount(0)
  expect(writes).toBe(2)
})
