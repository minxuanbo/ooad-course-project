import { test, expect } from '@playwright/test'
import { api, login, nav, password, run, saveCollection, search } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立的虚构验收库显式执行')

/** 直接新增后保留空角色，电话通过列表回读。 */
test('TC-R39 创建可搜索的新员工并回读电话和初始权限', async ({ page }) => {
  await login(page)
  await nav(page, '人员管理')
  await page.getByRole('button', { name: '新增员工', exact: true }).click()
  const form = page.getByRole('dialog')
  const username = 'ui-r39-' + run
  await form.getByLabel('工号', { exact: true }).fill(username)
  await form.getByLabel('姓名', { exact: true }).fill('验收新增员工')
  await form.getByRole('combobox', { name: '所属部门', exact: true }).selectOption('2')
  await form.getByLabel('初始口令', { exact: true }).fill(password)
  await form.getByLabel('手机号（可选）', { exact: true }).fill('13900003901')
  await form.getByRole('button', { name: '确认新增', exact: true }).click()
  await expect(form).toHaveCount(0)
  await search(page, '搜索人员', username)
  await expect(page.getByRole('row').filter({ hasText: username })).toContainText('工程部')
  const person = (await api(page, '/users?q=' + username)).items[0]
  expect(person.roles).toEqual([])
  expect(person.phone).toBe('13900003901')
  await expect(page.getByRole('row').filter({ hasText: username })).toContainText('13900003901')
  expect((await api(page, '/users/' + person.id + '/permissions')).permissions).toEqual([])
})

/** 选择继续配置时，使用实际人员角色候选和授权写入。 */
test('TC-R39 新增员工后直接保存初始角色', async ({ page }) => {
  await login(page)
  await nav(page, '人员管理')
  await page.getByRole('button', { name: '新增员工', exact: true }).click()
  const form = page.getByRole('dialog', { name: '新增员工', exact: true })
  const username = 'ui-r39-role-' + run
  await form.getByLabel('工号', { exact: true }).fill(username)
  await form.getByLabel('姓名', { exact: true }).fill('验收初始角色员工')
  await form.getByRole('combobox', { name: '所属部门', exact: true }).selectOption('2')
  await form.getByLabel('初始口令', { exact: true }).fill(password)
  await form.getByRole('button', { name: '新增并分配角色', exact: true }).click()

  const editor = page.getByRole('dialog', { name: '验收初始角色员工 · 分配初始角色', exact: true })
  await editor.getByRole('checkbox', { name: /普通员工/ }).check()
  await saveCollection(page)
  await expect(editor).toBeHidden()
  await search(page, '搜索人员', username)
  const record = (await api(page, '/users?q=' + username)).items[0]
  expect(record.roles.map(role => role.code)).toEqual(['employee'])
  expect(record.phone).toBeNull()
})
