import { test, expect } from '@playwright/test'
import { login, api, nav, search, saveCollection } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

test('TC-R13 人员跨页角色、空集合取消与确认', async ({ page }) => {
  await login(page)
  await api(page, '/users/5/roles', 'PUT', { ids: [4] })
  await api(page, '/users/5/department', 'PUT', { departmentId: 2 })
  await nav(page, '人员管理')
  await search(page, '搜索人员', 'ui-user-05')
  await page.getByRole('button', { name: '调整角色' }).click()
  const dialog = page.getByRole('dialog')
  await expect(dialog.getByText('已选 1 项')).toBeVisible()
  await dialog.getByRole('checkbox', { name: /验收空角色05/ }).check()
  await dialog.getByRole('button', { name: '下一页' }).click()
  await dialog.getByRole('checkbox', { name: /验收空角色35/ }).check()
  await expect(dialog.getByText('已选 3 项')).toBeVisible()
  await saveCollection(page)
  expect(
    (await api(page, '/users/5/roles')).roles.map((item) => item.id).sort((a, b) => a - b),
  ).toEqual([4, 5, 35])
  await page.reload()
  await search(page, '搜索人员', 'ui-user-05')
  await page.getByRole('button', { name: '调整角色' }).click()
  await expect(dialog.getByText('已选 3 项')).toBeVisible()
  for (const id of [4, 5, 35])
    await dialog.getByRole('button', { name: '移除ID ' + id, exact: true }).click()
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await expect(dialog.getByRole('alert')).toContainText('将撤销全部关联')
  await page.keyboard.press('Escape')
  expect((await api(page, '/users/5/roles')).roles).toHaveLength(3)
  await page.getByRole('button', { name: '调整角色' }).click()
  for (const id of [4, 5, 35])
    await dialog.getByRole('button', { name: '移除ID ' + id, exact: true }).click()
  await saveCollection(page, true)
  expect((await api(page, '/users/5/roles')).roles).toHaveLength(0)
})
