import { expect, test } from '@playwright/test'
import { fixture, hidden } from './permission-actions.fixture.mjs'

const base = '/api/role-constraints'
const types = [
  { code: 'CARDINALITY', name: '基数', bounds: true, prerequisites: false },
  { code: 'MUTEX', name: '互斥', bounds: false, prerequisites: false },
  { code: 'COREQUISITE', name: '共现', bounds: false, prerequisites: true },
]
const roles = [
  { id: 7, code: 'checker', name: '审核员', type: 'GLOBAL_CUSTOM', enabled: true },
  { id: 8, code: 'writer', name: '录入员', type: 'GLOBAL_CUSTOM', enabled: true },
]

/** 从角色与权限页定位授权规则入口。 */
async function openRoles(page) {
  await page.getByRole('navigation').getByRole('link', { name: '角色与权限', exact: true }).click()
}

/** 没有约束读取权时不显示入口，有局部路由也不能进入全局配置。 */
test('TC-R28-H 授权约束入口遵守实际读取和管理范围', async ({ page }) => {
  const state = await fixture(page, ['GET /api/roles', 'GET ' + base], { localScope: true })
  await openRoles(page)
  await hidden(page.getByRole('region', { name: '授权规则' }))
  await hidden(page.getByRole('button', { name: '授权约束', exact: true }))
  expect(state.calls.some(call => call.path === base)).toBe(false)
})

/** 共现可从角色候选选主成员和必需成员，写入冲突保留草稿。 */
test('TC-R28-I 共现选择、失败回显、保存回读和权限控制', async ({ page }) => {
  const state = await fixture(page, ['GET /api/roles', 'GET ' + base, 'POST ' + base], {
    roleCatalog: roles,
  })
  const submissions = []
  let persisted = []
  await page.route('**/api/role-constraints?*', async route => {
    await route.fulfill({
      json: { code: 'OK', data: { items: persisted, total: persisted.length, types } },
    })
  })
  await page.route('**/api/role-constraints', async route => {
    const definition = route.request().postDataJSON()
    submissions.push(definition)
    if (submissions.length === 1) {
      await route.fulfill({
        status: 409,
        json: { code: 'RBAC_CONSTRAINT_VIOLATION', message: '现有角色配置与规则冲突' },
      })
      return
    }
    persisted = [{ id: 10, definition }]
    await route.fulfill({ status: 201, json: { code: 'OK', data: persisted[0] } })
  })

  await openRoles(page)
  const entry = page.getByRole('region', { name: '授权规则' })
  await expect(entry).toContainText('互斥、共现和基数')
  await entry.getByRole('button', { name: '授权约束', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: '授权约束', exact: true })
  await dialog.getByRole('button', { name: '新增约束', exact: true }).click()
  await dialog.getByLabel('规则名称').fill('审核必须配套录入')
  await dialog.getByLabel('规则类型').selectOption('COREQUISITE')
  const members = dialog.getByRole('list', { name: '候选成员' })
  await members.getByRole('listitem').filter({ hasText: '审核员' })
    .getByRole('button', { name: '选为成员', exact: true }).click()
  await members.getByRole('listitem').filter({ hasText: '录入员' })
    .getByRole('button', { name: '选为必需', exact: true }).click()
  await dialog.getByRole('button', { name: '保存约束' }).click()
  await expect(dialog.getByRole('alert')).toHaveText('现有角色配置与规则冲突')
  await expect(dialog.getByLabel('规则名称')).toHaveValue('审核必须配套录入')
  await expect(dialog.getByRole('region', { name: '已选必需成员' })).toContainText('录入员')
  await dialog.getByRole('button', { name: '保存约束' }).click()
  const row = dialog.getByRole('row').filter({ hasText: '审核必须配套录入' })
  await expect(row).toContainText('共现')
  await hidden(row.getByRole('button', { name: '编辑', exact: true }))
  await hidden(row.getByRole('button', { name: '移除', exact: true }))
  expect(submissions).toEqual(Array.from({ length: 2 }, () => ({
    name: '审核必须配套录入', relation: 'USER_ROLE', type: 'COREQUISITE',
    memberIds: [7], requiredIds: [8],
  })))
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 权限成员可跨应用配置，切换目录不丢已经选择的编号。 */
for (const [type, name] of [['MUTEX', '跨应用互斥'], ['COREQUISITE', '跨应用共现']]) {
  test('TC-R28-O ' + name + '切换目录保留成员与方向', async ({ page }) => {
    await fixture(page, [
      'GET /api/roles', 'GET ' + base, 'POST ' + base,
      'GET /api/systems', 'GET /api/permissions/tree',
    ])
    const systems = [
      { id: 1, code: 'rbac', name: '权限管理系统' },
      { id: 2, code: 'course', name: '课程管理系统' },
    ]
    await page.route('**/api/systems', route => route.fulfill({
      json: { code: 'OK', data: systems },
    }))
    await page.route('**/api/permissions/tree?*', route => {
      const application = Number(new URL(route.request().url()).searchParams.get('systemId'))
      const row = application === 1
        ? { id: 14, code: 'rbac.read', name: '查看人员' }
        : { id: 21, code: 'course.write', name: '编辑课程' }
      return route.fulfill({
        json: { code: 'OK', data: [{ ...row, type: 'BUTTON', enabled: true, children: [] }] },
      })
    })
    let rule
    await page.route('**/api/role-constraints?*', route => route.fulfill({
      json: { code: 'OK', data: { types, items: rule ? [rule] : [], total: rule ? 1 : 0 } },
    }))
    await page.route('**/api/role-constraints', route => {
      rule = { id: 10, definition: route.request().postDataJSON() }
      return route.fulfill({ status: 201, json: { code: 'OK', data: rule } })
    })

    await openRoles(page)
    const entry = page.getByRole('region', { name: '授权规则' })
    await expect(entry).toContainText('互斥、共现和基数')
    await entry.getByRole('button', { name: '授权约束', exact: true }).click()
    const dialog = page.getByRole('dialog', { name: '授权约束', exact: true })
    await dialog.getByRole('button', { name: '新增约束', exact: true }).click()
    await dialog.getByLabel('规则名称').fill(name)
    await dialog.getByLabel('规则类型').selectOption(type)
    await dialog.getByLabel('约束关系').selectOption('ROLE_PERMISSION')
    const needsCompanion = type === 'COREQUISITE'
    await expect(dialog.getByText('只选必需成员时，不要求同时选择规则成员。', { exact: false }))
      .toHaveCount(needsCompanion ? 1 : 0)
    const members = dialog.getByRole('list', { name: '候选成员' })
    await members.getByRole('listitem').filter({ hasText: '查看人员' })
      .getByRole('button', { name: '选为成员', exact: true }).click()
    await dialog.getByRole('combobox', { name: '应用', exact: true }).selectOption('2')
    await members.getByRole('listitem').filter({ hasText: '编辑课程' })
      .getByRole('button', { name: needsCompanion ? '选为必需' : '选为成员', exact: true }).click()
    await expect(dialog.getByRole('region', { name: '已选成员' })).toContainText('查看人员')
    await dialog.getByRole('button', { name: '保存约束' }).click()
    await expect(dialog.getByRole('row').filter({ hasText: name })).toContainText('角色与权限')
    expect(rule.definition).toMatchObject({
      relation: 'ROLE_PERMISSION', type, memberIds: needsCompanion ? [14] : [14, 21],
    })
    if (needsCompanion) expect(rule.definition.requiredIds).toEqual([21])
  })
}

/** 全局管理员也须单独取得读取权限，不能仅凭管理级别显示规则区。 */
test('TC-R28-H 无读取权限时隐藏整个授权约束区域', async ({ page }) => {
  const state = await fixture(page, ['GET /api/roles'])
  await openRoles(page)
  await expect(page.getByRole('heading', { name: '角色与权限' })).toBeVisible()
  await hidden(page.getByRole('region', { name: '授权规则' }))
  await hidden(page.getByRole('button', { name: '授权约束', exact: true }))
  expect(state.calls.some(call => call.path === base)).toBe(false)
})

/** 窄屏不挤压按钮，也不会提前加载约束数据。 */
test('TC-R28-H 窄屏完整显示授权规则及入口', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  const state = await fixture(page, ['GET /api/roles', 'GET ' + base])
  await openRoles(page)
  const entry = page.getByRole('region', { name: '授权规则' })
  const action = entry.getByRole('button', { name: '授权约束', exact: true })
  await expect(action).toBeVisible()
  await expect(action).toHaveAttribute('aria-haspopup', 'dialog')
  const box = await action.boundingBox()
  expect(box.x).toBeGreaterThanOrEqual(0)
  expect(box.x + box.width).toBeLessThanOrEqual(390)
  expect(state.calls.some(call => call.path === base)).toBe(false)
})
