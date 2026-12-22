import { test, expect } from '@playwright/test'
import { login, api, nav, run, search, saveCollection } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

/** 保留原会话，分别核对菜单提示和服务端实际准入。 */
async function expectDepartmentsDenied(observer) {
  await observer.reload()
  await expect(observer.getByRole('navigation').getByRole('link', { name: '部门管理' })).toHaveCount(0)
  const status = await observer.evaluate(async () => {
    const response = await fetch('/api/departments', {
      headers: { Authorization: 'Bearer ' + sessionStorage.getItem('rbacToken') },
    })
    return response.status
  })
  expect(status).toBe(403)
}

/** 通过编辑弹窗切换角色状态，等待二次确认提交完成。 */
async function changeStatus(page, enabled) {
  const dialog = page.getByRole('dialog')
  await page.getByRole('button', { name: '编辑', exact: true }).click()
  await dialog.getByLabel('启用角色').setChecked(enabled)
  await dialog.getByRole('button', { name: '保存', exact: true }).click()
  await dialog.getByRole('button', { name: '确认保存共享配置' }).click()
  await expect(dialog).toBeHidden()
}

test('TC-R06 角色权限非空/空集合、启停与授权即时失效', async ({ page, context }) => {
  await login(page)
  // 独立角色避免失败中断时污染其他用例所依赖的共享角色。
  const code = 'ui-departments-' + run
  const departments = await api(page, '/roles', 'POST', { code, name: code })
  const entry = await api(page, '/roles', 'POST', {
    code: 'ui-entry-' + run,
    name: '验收登录-' + run,
  })
  const permissions = await api(page, '/permissions/tree?systemId=1')
  const loginId = permissions.find((item) => item.code === 'rbac.login').id
  const departmentsId = permissions.find((item) => item.code === 'rbac.departments.menu').id
  const path = '/roles/' + departments.id + '/permissions'
  const roles = '/users/7/roles'
  const before = (await api(page, roles)).roles.map((role) => role.id)
  const assigned = [...before, departments.id, entry.id]
  await api(page, '/roles/' + entry.id + '/permissions', 'PUT', { ids: [loginId] })
  const observer = await context.newPage()
  try {
    await api(page, roles, 'PUT', { ids: assigned })
    await nav(page, '角色与权限')
    await search(page, '搜索角色', code)
    await page.getByRole('button', { name: '配置权限' }).click()
    const dialog = page.getByRole('dialog')
    await dialog.getByRole('checkbox', { name: '部门管理菜单 菜单', exact: true }).check()
    await saveCollection(page)
    expect((await api(page, path)).ids).toEqual([departmentsId])
    await login(observer, 'ui-user-07')
    await api(observer, '/departments')
    await changeStatus(page, false)
    await expectDepartmentsDenied(observer)
    expect(new Set((await api(page, roles)).roles.map((role) => role.id))).toEqual(new Set(assigned))

    await changeStatus(page, true)
    await api(observer, '/departments')
    await page.getByRole('button', { name: '配置权限' }).click()
    await dialog.getByRole('button', { name: '移除ID ' + departmentsId, exact: true }).click()
    await saveCollection(page, true)
    expect((await api(page, path)).ids).toEqual([])
    await expectDepartmentsDenied(observer)
  } finally {
    await observer.close()
    await api(page, roles, 'PUT', { ids: before })
  }
})
