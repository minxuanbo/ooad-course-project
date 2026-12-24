import { expect, test } from '@playwright/test'
import { api, login, nav, password, run } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立虚构验收库执行')

/** 同一组角色仅约束指定员工，另一员工不受影响，移除规则后可重试。 */
test('TC-R25-J 创建、回读和删除指定员工的互斥规则后重新分配', async ({ page }) => {
  await login(page)
  const prefix = 'ui-r25-' + run
  const first = await api(page, '/roles', 'POST', { code: prefix + '-a', name: '验收职责甲' })
  const second = await api(page, '/roles', 'POST', { code: prefix + '-b', name: '验收职责乙' })
  const employee = await api(page, '/users', 'POST', {
    username: prefix, name: '约束验收员工', departmentId: 2, password,
  })
  const other = await api(page, '/users', 'POST', {
    username: 'other-' + run, name: '范围外员工', departmentId: 2, password,
  })
  const assigned = '/users/' + employee.id + '/roles'
  await api(page, assigned, 'PUT', { ids: [first.id] })
  await nav(page, '授权约束')
  await page.getByRole('button', { name: '新增约束', exact: true }).click()
  const panel = page.getByRole('dialog', { name: '新增约束', exact: true })
  await panel.getByLabel('规则名称').fill(prefix)
  await panel.getByLabel('规则类型').selectOption('MUTEX')
  await panel.getByRole('combobox', { name: '适用范围', exact: true }).selectOption('INCLUDE')
  await panel.getByLabel('搜索员工').fill(prefix)
  await panel.getByRole('button', { name: '查找' }).click()
  await panel.getByRole('checkbox', { name: new RegExp(prefix) }).check()
  await panel.getByLabel('搜索成员').fill(prefix)
  await panel.getByRole('button', { name: '搜索', exact: true }).click()
  const choices = panel.getByRole('list', { name: '候选成员' })
  for (const role of [first, second]) {
    await choices.getByRole('listitem').filter({ hasText: role.code })
      .getByRole('button', { name: '选为成员', exact: true }).click()
  }
  await panel.getByRole('button', { name: '保存约束' }).click()
  await expect(panel).toHaveCount(0)
  await page.getByLabel('约束名称', { exact: true }).fill(prefix)
  await page.getByRole('button', { name: '查询', exact: true }).click()
  const row = page.getByRole('row').filter({ hasText: prefix })
  await expect(row).toContainText('互斥')
  await expect(row).toContainText('仅指定员工')
  const rule = (await api(page, '/role-constraints?keyword=' + prefix)).items.find(item => item.definition.name === prefix)
  expect(rule.definition).toMatchObject({ scope: 'INCLUDE', scopeIds: [employee.id], memberIds: [first.id, second.id] })
  const outside = '/users/' + other.id + '/roles'
  await api(page, outside, 'PUT', { ids: [first.id, second.id] })
  expect((await api(page, outside)).roles.map(role => role.id)).toEqual([first.id, second.id])
  await expect(api(page, assigned, 'PUT', { ids: [first.id, second.id] }))
    .rejects.toThrow(/RBAC_CONSTRAINT_VIOLATION/)
  expect((await api(page, assigned)).roles.map(role => role.id)).toEqual([first.id])
  await row.getByRole('button', { name: '删除', exact: true }).click()
  await page.getByRole('button', { name: '确认删除' }).click()
  await expect(page.getByText('暂无匹配的约束，请调整筛选条件。')).toBeVisible()
  await api(page, assigned, 'PUT', { ids: [first.id, second.id] })
  expect((await api(page, assigned)).roles.map(role => role.id)).toEqual([first.id, second.id])
})
