import { test, expect } from '@playwright/test'
import { expectCenteredDialog, preview } from './prototype-alignment.fixture.mjs'

test('TC-R18 权限详情显示单操作真实映射并使用居中弹窗配置', async ({ page }) => {
  await preview(page)
  await page.goto('/resources')
  const tree = page.getByRole('list', { name: '权限目录节点' })
  // 原型中的菜单未映射查询人员，独立读取保留在展开后的目录中。
  await tree.getByRole('button', { name: '展开人员管理菜单', exact: true }).click()
  await tree.getByRole('button', { name: '查询人员 独立查看项', exact: true }).click()
  await expect(page.locator('.permission-fields')).toContainText('rbac.users.read')
  await expect(page.locator('.mapped-api')).toHaveCount(1)
  await expect(page.locator('.mapped-api')).toContainText('/api/users')
  await tree.getByRole('button', { name: '查看人员角色 按钮', exact: true }).click()
  await expect(page.locator('.mapped-api')).toContainText('/api/users/{id}/roles')
  await page.getByRole('button', { name: '配置映射', exact: true }).click()
  await expectCenteredDialog(page, page.getByRole('dialog'))
  await page.keyboard.press('Escape')
  await page.getByRole('button', { name: 'API资源', exact: true }).click()
  await expect(page.locator('tbody tr')).toHaveCount(20)
})
