import { test, expect } from '@playwright/test'
import { api, login, nav, password, run, search } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

/** 真实页面保存父角色，失败后保留未提交配置并以服务器读回为准。 */
test('TC-R41 角色继承维护、循环反馈和已保存关系回读', async ({ page }) => {
  await login(page)
  await nav(page, '角色与权限')
  const prefix = 'ui-hierarchy-' + run
  const [child, parent] = await Promise.all(['child', 'parent'].map((suffix) =>
    api(page, '/roles', 'POST', { code: `${prefix}-${suffix}`, name: `验收继承${suffix}` })))
  const open = async (role) => {
    await search(page, '搜索角色', role.code)
    await page.getByRole('row').filter({ hasText: role.code })
      .getByRole('button', { name: '角色继承', exact: true }).click()
  }

  await page.setViewportSize({ width: 1100, height: 580 })
  await open(child)
  const drawer = page.getByRole('dialog')
  const candidates = drawer.getByRole('region', { name: '候选父角色' })
  const save = drawer.getByRole('button', { name: '保存继承', exact: true })
  await expect(candidates.getByRole('checkbox')).toHaveCount(6)
  await expect(save).toBeDisabled()
  await expect(save).toBeInViewport({ ratio: 1 })
  await candidates.getByRole('button', { name: '下一页', exact: true }).click()
  await expect(candidates.getByText(/第 2 页/)).toBeVisible()
  await drawer.getByLabel('搜索父角色').fill(prefix)
  await drawer.getByRole('button', { name: '搜索', exact: true }).click()
  await drawer.getByRole('checkbox', { name: new RegExp(parent.code) }).check()
  await expect(save).toBeInViewport({ ratio: 1 })
  await save.click()
  await drawer.getByRole('button', { name: '确认保存继承', exact: true }).click()
  await expect(drawer).toBeHidden()
  expect((await api(page, `/roles/${child.id}/parents`)).parents.map((role) => role.id))
    .toEqual([parent.id])

  await open(parent)
  await drawer.getByLabel('搜索父角色').fill(prefix)
  await drawer.getByRole('button', { name: '搜索', exact: true }).click()
  const cycle = drawer.getByRole('checkbox', { name: new RegExp(child.code) })
  await cycle.check()
  await drawer.getByRole('button', { name: '保存继承', exact: true }).click()
  await drawer.getByRole('button', { name: '确认保存继承', exact: true }).click()
  await expect(drawer.getByRole('alert')).toContainText('循环')
  await expect(cycle).toBeChecked()
  expect((await api(page, `/roles/${parent.id}/parents`)).parents).toEqual([])
  await drawer.getByRole('button', { name: '关闭', exact: true }).click()

  await open(child)
  await expect(drawer.getByRole('region', { name: '直接父角色' })).toContainText(parent.code)
})

/** 同一浏览器会话刷新后，菜单和独立按钮按当前继承来源分别消失。 */
test('TC-R41 继承菜单和人员有效权限按钮，撤销后原会话更新', async ({ page, browser }) => {
  await login(page)
  const username = 'ui-r41-' + run
  const person = await api(page, '/users', 'POST', {
    username,
    name: '验收继承员工',
    departmentId: 2,
    password,
  })
  const [child, read, detail] = await Promise.all(['child', 'read', 'detail'].map(suffix =>
    api(page, '/roles', 'POST', { code: username + '-' + suffix, name: '继承验收 ' + suffix })))
  const tree = await api(page, '/permissions/tree')
  const flatten = nodes => nodes.flatMap(node => [node, ...flatten(node.children ?? [])])
  const catalog = flatten(tree)
  const permissionId = code => catalog.find(permission => permission.code === code).id
  await api(page, '/roles/' + child.id + '/permissions', 'PUT', { ids: [permissionId('rbac.login')] })
  await api(page, '/roles/' + read.id + '/permissions', 'PUT', { ids: [permissionId('rbac.users.read')] })
  await api(page, '/roles/' + detail.id + '/permissions', 'PUT', {
    ids: [permissionId('rbac.users.permissions.read')],
  })
  const parents = '/roles/' + child.id + '/parents'
  await api(page, parents, 'PUT', { ids: [read.id, detail.id] })
  await api(page, '/users/' + person.id + '/roles', 'PUT', { ids: [child.id] })

  const employee = await browser.newPage({ baseURL: process.env.UI_BASE_URL })
  try {
    await login(employee, username)
    await nav(employee, '人员管理')
    await search(employee, '搜索人员', username)
    const row = employee.getByRole('row').filter({ hasText: username })
    const permissions = row.getByRole('button', { name: '有效权限', exact: true })
    await permissions.click()
    await expect(employee.getByRole('dialog')).toContainText('继承')
    await employee.keyboard.press('Escape')

    await api(page, parents, 'PUT', { ids: [read.id] })
    await employee.reload()
    await search(employee, '搜索人员', username)
    await expect(row).toBeVisible()
    await expect(permissions).toHaveCount(0)

    await api(page, parents, 'PUT', { ids: [] })
    await employee.reload()
    const navigation = employee.getByRole('navigation')
    await expect(navigation.getByRole('link', { name: '我的权限', exact: true })).toBeVisible()
    await expect(navigation.getByRole('link', { name: '人员管理', exact: true })).toHaveCount(0)
  } finally {
    await employee.close()
  }
})
