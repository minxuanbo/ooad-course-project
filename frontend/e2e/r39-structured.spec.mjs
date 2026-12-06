import { test, expect } from '@playwright/test'
import { api, login, nav, password, run, search } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

test('TC-R39 创建可搜索的新员工并回读部门和初始权限', async ({ page }) => {
  await login(page)
  await nav(page, '人员管理')
  await page.getByRole('button', { name: '新增员工', exact: true }).click()
  const form = page.getByRole('dialog')
  const username = 'ui-r39-' + run
  await form.getByLabel('工号', { exact: true }).fill(username)
  await form.getByLabel('姓名', { exact: true }).fill('验收新增员工')
  await form.getByRole('combobox', { name: '所属部门', exact: true }).selectOption('2')
  await form.getByLabel('初始口令', { exact: true }).fill(password)
  await form.getByRole('button', { name: '确认新增', exact: true }).click()
  await expect(form).toHaveCount(0)
  await search(page, '搜索人员', username)
  await expect(page.getByRole('row').filter({ hasText: username })).toContainText('工程部')
  const person = (await api(page, '/users?q=' + username)).items[0]
  expect(person.roles).toEqual([])
  expect((await api(page, '/users/' + person.id + '/permissions')).permissions).toEqual([])
})
