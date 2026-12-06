import { test, expect } from '@playwright/test'
import { login, api, nav, search } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

test('TC-R11 编辑中范围变化返回403并禁用再次保存，同级只读', async ({ page, context }) => {
  const warnings = []
  page.on('console', (message) => {
    if (message.type() === 'warning' && message.text().includes('[Vue warn]'))
      warnings.push(message.text())
  })
  const admin = await context.newPage()
  await login(admin)
  await api(admin, '/users/6/department', 'PUT', { departmentId: 2 })
  await api(admin, '/users/6/roles', 'PUT', { ids: [4] })
  await login(page, 'ui-manager')
  await nav(page, '人员管理')
  await search(page, '搜索人员', 'ui-peer')
  await expect(page.getByRole('button', { name: '调整角色' })).toHaveCount(0)
  await page.getByRole('button', { name: '查看角色' }).click()
  const dialog = page.getByRole('dialog')
  await expect(dialog.getByRole('button', { name: '保存完整集合' })).toHaveCount(0)
  await expect(dialog.getByRole('textbox', { name: '搜索候选' })).toBeDisabled()
  await expect(dialog.getByRole('button', { name: '移除ID 2' })).toHaveCount(0)
  await page.keyboard.press('Escape')
  await search(page, '搜索人员', 'ui-user-06')
  await page.getByRole('button', { name: '调整角色' }).click()
  await expect(dialog.getByText('已选 1 项')).toBeVisible()
  await dialog.getByRole('button', { name: '移除ID 4', exact: true }).click()
  await api(admin, '/users/6/department', 'PUT', { departmentId: 4 })
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  const denied = page.waitForResponse(
    (response) =>
      response.url().endsWith('/users/6/roles') && response.request().method() === 'PUT',
  )
  await dialog.getByRole('button', { name: '确认撤销全部关联' }).click()
  expect((await denied).status()).toBe(403)
  await expect(dialog.getByText(/已禁用本次保存/)).toBeVisible()
  await expect(dialog.getByRole('button', { name: '确认撤销全部关联' })).toHaveCount(0)
  expect((await api(admin, '/users/6/roles')).roles.map((item) => item.id)).toEqual([4])
  await page.keyboard.press('Escape')
  const moved = page.getByRole('row').filter({ hasText: 'ui-user-06' })
  await expect(moved).toContainText('财务部')
  await expect(moved.getByRole('button', { name: '查看角色', exact: true })).toBeEnabled()
  await expect(moved.getByRole('button', { name: '调动归属', exact: true })).toHaveCount(0)
  await expect(moved.getByRole('button', { name: '停用', exact: true })).toHaveCount(0)
  await api(admin, '/users/6/department', 'PUT', { departmentId: 2 })
  await admin.close()
  expect(warnings).toEqual([])
})
