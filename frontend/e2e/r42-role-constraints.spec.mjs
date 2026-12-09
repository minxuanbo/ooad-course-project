import { expect, test } from '@playwright/test'
import { api, login, nav, password, run } from './structured.fixture.mjs'

test.skip(process.env.UI_ACCEPTANCE !== '1', '仅在独立虚构验收库执行')

/** 从角色页创建真实规则，并用同一真实后端验证冲突、撤销与重试。 */
test('TC-R42-J 创建、回读和移除互斥规则后重新分配', async ({ page }) => {
  await login(page)
  const prefix = 'ui-r42-' + run
  const first = await api(page, '/roles', 'POST', { code: prefix + '-a', name: '验收职责甲' })
  const second = await api(page, '/roles', 'POST', { code: prefix + '-b', name: '验收职责乙' })
  const employee = await api(page, '/users', 'POST', {
    username: prefix, name: '约束验收员工', departmentId: 2, password,
  })
  const assigned = '/users/' + employee.id + '/roles'
  await api(page, assigned, 'PUT', { ids: [first.id] })
  await nav(page, '角色与权限')
  await page.getByRole('button', { name: '授权约束', exact: true }).click()
  const panel = page.getByRole('dialog', { name: '授权约束', exact: true })
  await panel.getByRole('button', { name: '新增约束', exact: true }).click()
  await panel.getByLabel('规则名称').fill(prefix)
  await panel.getByLabel('规则类型').selectOption('MUTEX')
  await panel.getByLabel('搜索成员').fill(prefix)
  await panel.getByRole('button', { name: '搜索', exact: true }).click()
  const choices = panel.getByRole('list', { name: '候选成员' })
  for (const role of [first, second]) {
    await choices.getByRole('listitem').filter({ hasText: role.code })
      .getByRole('button', { name: '选为成员', exact: true }).click()
  }
  await panel.getByRole('button', { name: '保存约束' }).click()
  const row = panel.getByRole('row').filter({ hasText: prefix })
  await expect(row).toContainText('互斥')
  const rule = (await api(page, '/role-constraints')).items.find(item => item.definition.name === prefix)
  expect(rule.definition.memberIds).toEqual([first.id, second.id])
  await expect(api(page, assigned, 'PUT', { ids: [first.id, second.id] }))
    .rejects.toThrow(/RBAC_CONSTRAINT_VIOLATION/)
  expect((await api(page, assigned)).roles.map(role => role.id)).toEqual([first.id])
  await row.getByRole('button', { name: '移除', exact: true }).click()
  await panel.getByRole('button', { name: '确认移除' }).click()
  await expect(row).toHaveCount(0)
  await api(page, assigned, 'PUT', { ids: [first.id, second.id] })
  expect((await api(page, assigned)).roles.map(role => role.id)).toEqual([first.id, second.id])
})
