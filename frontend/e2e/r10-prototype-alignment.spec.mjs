import { test, expect } from '@playwright/test'
import { preview } from './prototype-alignment.fixture.mjs'

test('TC-R10 部门选择、直属员工与含下级、键盘创建及取消删除', async ({ page }) => {
  const { requests } = await preview(page)
  await page.goto('/departments')
  await page
    .locator('.department-tree .department-select')
    .filter({ hasText: '工程管理部' })
    .first()
    .click()
  await expect(page.locator('#current-department-title')).toHaveText('工程管理部')
  await page.getByRole('button', { name: '查看员工', exact: true }).first().click()
  const dialog = page.getByRole('dialog')
  await expect(dialog.getByLabel('查看范围')).toHaveValue('DIRECT')
  await dialog.getByLabel('查看范围').selectOption('SUBTREE')
  await expect(dialog).toContainText('滨江项目部')
  await page.keyboard.press('Escape')
  expect(
    requests.some(
      (item) => item.path === '/users' && item.query.get('departmentScope') === 'SUBTREE',
    ),
  ).toBe(true)
  await page.getByRole('button', { name: '新增下级', exact: true }).click()
  await dialog.getByLabel('部门名称').fill('界面验收空项目')
  await dialog.getByLabel('部门名称').press('Enter')
  await expect(dialog).toBeHidden()
  const row = page.getByRole('row').filter({ hasText: '界面验收空项目' })
  await row.getByRole('button', { name: '删除', exact: true }).click()
  await page.keyboard.press('Escape')
  await expect(row).toBeVisible()
})
