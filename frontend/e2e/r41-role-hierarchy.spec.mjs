import { test, expect } from '@playwright/test'
import { api, login, nav, run, search } from './structured.fixture.mjs'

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

  await open(child)
  const drawer = page.getByRole('dialog')
  await drawer.getByLabel('搜索父角色').fill(prefix)
  await drawer.getByRole('button', { name: '搜索', exact: true }).click()
  await drawer.getByRole('checkbox', { name: new RegExp(parent.code) }).check()
  await drawer.getByRole('button', { name: '保存继承', exact: true }).click()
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
