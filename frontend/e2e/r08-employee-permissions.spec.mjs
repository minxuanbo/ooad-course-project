import { test, expect } from '@playwright/test'
import { api, login, nav, search } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

test('TC-R08 获授可查看跨部门有效权限，未获授则隐藏入口', async ({ page }) => {
  await login(page, 'ui-manager')
  await nav(page, '人员管理')
  await search(page, '搜索人员', 'ui-peer')
  const row = page.getByRole('row').filter({ hasText: 'ui-peer' })
  await row.getByRole('button', { name: '有效权限', exact: true }).click()
  const drawer = page.getByRole('dialog')
  await expect(drawer).toContainText('部门经理')
  await expect(drawer).toContainText('登录资格')
  await page.keyboard.press('Escape')
  await search(page, '搜索人员', 'ui-admin')
  const admin = page.getByRole('row').filter({ hasText: 'ui-admin' })
  await admin.getByRole('button', { name: '有效权限', exact: true }).click()
  await expect(drawer).toContainText('系统管理员')
  await page.keyboard.press('Escape')

  await page.getByRole('button', { name: /账号菜单/ }).press('Enter')
  await page.getByRole('button', { name: '退出登录', exact: true }).click()
  await login(page, 'ui-project')
  await nav(page, '人员管理')
  await search(page, '搜索人员', 'ui-admin')
  await expect(admin).toBeVisible()
  await expect(admin.getByRole('button', { name: '有效权限', exact: true })).toHaveCount(0)
  await expect(api(page, '/users/1/permissions')).rejects.toThrow('PERMISSION_DENIED')
})
