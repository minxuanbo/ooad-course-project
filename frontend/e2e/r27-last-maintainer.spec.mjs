import { test, expect } from '@playwright/test'
import { login, api, nav, search } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

test('TC-R27 最后维护者拒绝后保留草稿、请求号和原始授权', async ({ page }) => {
  await login(page)
  const before = (await api(page, '/roles/1/permissions')).ids
  await nav(page, '角色与权限')
  await search(page, '搜索角色', 'system-admin')
  await page.getByRole('button', { name: '配置权限' }).click()
  const dialog = page.getByRole('dialog')
  for (const id of before)
    await dialog.getByRole('button', { name: '移除ID ' + id, exact: true }).click()
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await dialog.getByRole('button', { name: '确认撤销全部关联' }).click()
  await dialog.getByText('技术详情').click()
  await expect(dialog.locator('.error')).toContainText('LAST_ADMIN_REQUIRED')
  await expect(dialog.locator('.error')).toContainText('请求号')
  await expect(dialog.getByText('已选 0 项')).toBeVisible()
  expect((await api(page, '/roles/1/permissions')).ids).toEqual(before)
  await page.keyboard.press('Escape')
})
