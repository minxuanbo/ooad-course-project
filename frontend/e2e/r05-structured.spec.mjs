import { test, expect } from '@playwright/test'
import { login, api, nav, search, saveCollection } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

test('TC-R05 角色权限非空/空集合、启停与授权即时失效', async ({ page, context }) => {
  await login(page)
  await api(page, '/roles/5', 'PATCH', { name: '验收空角色05', enabled: true })
  await api(page, '/roles/5/permissions', 'PUT', { ids: [] })
  const permissions = await api(page, '/permissions/tree?systemId=1')
  const loginPermission = permissions.find((item) => item.code === 'rbac.login')
  expect(loginPermission).toBeDefined()
  // 验收账号通过单独角色保留登录资格，角色 5 只贡献被测的总览权限。
  await api(page, '/roles/6/permissions', 'PUT', { ids: [loginPermission.id] })
  await api(page, '/users/7/roles', 'PUT', { ids: [4, 5, 6] })
  await nav(page, '角色与权限')
  await search(page, '搜索角色', 'ui-extra-05')
  await page.getByRole('button', { name: '配置权限' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByRole('checkbox', { name: /rbac.overview.read/ }).check()
  await saveCollection(page)
  expect((await api(page, '/roles/5/permissions')).ids).toEqual([1])
  const observer = await context.newPage()
  await login(observer, 'ui-user-07')
  await page.getByRole('button', { name: '编辑' }).click()
  await dialog.getByLabel('启用角色').uncheck()
  await dialog.getByRole('button', { name: '保存', exact: true }).click()
  await dialog.getByRole('button', { name: '确认保存共享配置' }).click()
  await expect(dialog).toBeHidden()
  await observer.reload()
  await expect(observer.getByText('当前账号没有范围总览权限。', { exact: false })).toBeVisible()
  expect(
    await observer.evaluate(
      async () =>
        (
          await fetch('/api/overview', {
            headers: {
              Authorization: 'Bearer ' + sessionStorage.getItem('rbacToken'),
            },
          })
        ).status,
    ),
  ).toBe(403)
  expect((await api(page, '/users/7/roles')).roles.map((item) => item.id)).toEqual([4, 5, 6])
  await page.getByRole('button', { name: '编辑' }).click()
  await dialog.getByLabel('启用角色').check()
  await dialog.getByRole('button', { name: '保存', exact: true }).click()
  await dialog.getByRole('button', { name: '确认保存共享配置' }).click()
  await expect(dialog).toBeHidden()
  await login(observer, 'ui-user-07')
  await page.getByRole('button', { name: '配置权限' }).click()
  await dialog.getByRole('button', { name: '移除ID 1', exact: true }).click()
  await saveCollection(page, true)
  expect((await api(page, '/roles/5/permissions')).ids).toEqual([])
  await observer.reload()
  await expect(observer.getByText('当前账号没有范围总览权限。', { exact: false })).toBeVisible()
  expect(
    await observer.evaluate(
      async () =>
        (
          await fetch('/api/overview', {
            headers: {
              Authorization: 'Bearer ' + sessionStorage.getItem('rbacToken'),
            },
          })
        ).status,
    ),
  ).toBe(403)
  await observer.close()
})
