import { test, expect } from '@playwright/test'
import { api, login, nav, run, search } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在本机隔离的虚构验收库执行')

/** 服务端回读已授权限，拒绝带授权的角色，用户主动清空后可重新确认。 */
test('TC-R21 清空权限后删除自定义角色', async ({ page }) => {
  await login(page)
  const code = 'ui-delete-role-' + run
  const role = await api(page, '/roles', 'POST', { name: '删除角色验收', code })
  const loginId = (await api(page, '/permissions/tree')).find(node => node.login).id
  const path = '/roles/' + role.id + '/permissions'
  await api(page, path, 'PUT', { ids: [loginId] })
  await nav(page, '角色与权限')
  await search(page, '搜索角色', code)
  await page.getByRole('row').filter({ hasText: code }).getByRole('button', { name: '删除' }).click()
  const dialog = page.getByRole('dialog')
  const confirm = dialog.getByRole('button', { name: '确认删除' })
  await confirm.click()
  await expect(dialog.getByRole('alert')).toContainText('请先清空')
  expect((await api(page, path)).ids).toEqual([loginId])
  await api(page, path, 'PUT', { ids: [] })
  await confirm.click()
  await expect(dialog).toBeHidden()
  await expect(page.getByText('暂无匹配角色')).toBeVisible()
  expect((await api(page, '/roles?q=' + code)).total).toBe(0)
})
