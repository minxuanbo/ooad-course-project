import { test, expect } from '@playwright/test'
import { api, login, nav, run, search } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在本机隔离的虚构验收库执行')

/** 首次只有默认登录资格，删除后登记记录和默认资格一并清除，允许复用编码。 */
test('TC-R16 直接删除误建应用并复用编码', async ({ page }) => {
  await login(page)
  const code = 'ui-delete-' + run
  const create = () => api(page, '/systems', 'POST', { name: '误建验收应用', code })
  const target = await create()
  await nav(page, '应用管理')
  await search(page, '搜索应用', code)
  await page.getByRole('row').filter({ hasText: code }).getByRole('button', { name: '删除' }).click()
  await page.getByRole('dialog').getByRole('button', { name: '确认删除' }).click()
  await expect(page.getByText('暂无匹配应用')).toBeVisible()
  expect((await api(page, '/systems/page?q=' + code)).total).toBe(0)
  expect((await create()).id).not.toEqual(target.id)
})
