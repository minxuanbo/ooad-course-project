import { test, expect } from '@playwright/test'
import { fixture, role } from './permission-actions.fixture.mjs'

const grants = ['GET /api/roles', 'DELETE /api/roles/{id}']

test('TC-R26 局部管理者即使被授予删除接口也不能删除角色', async ({ page }) => {
  await fixture(page, grants, { localScope: true })
  await page.getByRole('navigation').getByRole('link', { name: '角色与权限' }).click()
  const row = page.getByRole('row').filter({ hasText: role.code })
  await expect(row).toBeVisible()
  await expect(row.getByRole('button', { name: '删除' })).toHaveCount(0)
})

test('TC-R26 只允许删除普通自定义角色，删除前确认并处理引用冲突', async ({ page }) => {
  const roleCatalog = [
    { ...role, id: 5, type: 'SYSTEM_BUILTIN', name: '系统管理员' },
    { ...role, id: 6, type: 'APPLICATION_PRESET', name: '应用预置角色' },
    role,
  ]
  await fixture(page, grants, { roleCatalog })
  const requests = []
  await page.route('**/api/roles/7', route => {
    requests.push(route.request().method())
    if (requests.length === 1) return route.fulfill({
      status: 409, json: { code: 'IN_USE', message: '仍有员工持有该角色，请先撤销。' },
    })
    roleCatalog.pop()
    return route.fulfill({ status: 204 })
  })
  await page.getByRole('navigation').getByRole('link', { name: '角色与权限' }).click()
  const remove = page.getByRole('button', { name: '删除', exact: true })
  await expect(remove).toHaveCount(1)
  await remove.click()
  const dialog = page.getByRole('dialog', { name: '删除角色' })
  await expect(dialog).toContainText(role.name)
  await page.keyboard.press('Escape')
  expect(requests).toEqual([])
  await remove.click()
  await dialog.getByRole('button', { name: '确认删除' }).click()
  await expect(dialog.getByRole('alert')).toContainText('仍有员工持有该角色')
  await dialog.getByRole('button', { name: '确认删除' }).click()
  await expect(dialog).toBeHidden()
  await expect(page.getByRole('row')).toHaveCount(3)
  await expect(remove).toHaveCount(0)
  expect(requests).toEqual(['DELETE', 'DELETE'])
})
