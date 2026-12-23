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

const entry = page => page.getByRole('navigation').getByRole('link', { name: '授权约束', exact: true })

/** 从独立菜单进入约束列表，只有写入时打开弹窗。 */
async function createRule(page) {
  await entry(page).click()
  await page.getByRole('button', { name: '新增约束', exact: true }).click()
  return page.getByRole('dialog', { name: '新增约束', exact: true })
}

/** 没有约束读取权时不显示入口，有局部路由也不能进入全局配置。 */
test('TC-R31-H 授权约束入口遵守实际读取和管理范围', async ({ page }) => {
  const state = await fixture(page, ['GET /api/roles', 'GET ' + base], { localScope: true })
  await hidden(entry(page))
  expect(state.calls.some(call => call.path === base)).toBe(false)
})

/** 共现可从角色候选选主成员和必需成员，写入冲突保留草稿。 */
test('TC-R31-I 共现选择、失败回显、保存回读和权限控制', async ({ page }) => {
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
        json: { code: 'RBAC_CONSTRAINT_VIOLATION', message: '缺少「录入员」，请先为该员工补选此角色。',
          requestId: 'trace-rule-409', data: { relation: 'USER_ROLE', conflictIds: [7, 8] } },
      })
      return
    }
    persisted = [{ id: 10, definition, memberLabels: { 7: '审核员', 8: '录入员' }, description: '拥有审核员时必须同时拥有录入员' }]
    await route.fulfill({ status: 201, json: { code: 'OK', data: persisted[0] } })
  })

  const dialog = await createRule(page)
  await dialog.getByLabel('规则名称').fill('审核必须配套录入')
  await dialog.getByLabel('规则类型').selectOption('COREQUISITE')
  const members = dialog.getByRole('list', { name: '候选成员' })
  await members.getByRole('listitem').filter({ hasText: '审核员' })
    .getByRole('button', { name: '选为成员', exact: true }).click()
  await members.getByRole('listitem').filter({ hasText: '录入员' })
    .getByRole('button', { name: '选为必需', exact: true }).click()
  await dialog.getByRole('button', { name: '保存约束' }).click()
  await expect(dialog.getByRole('alert')).toContainText('缺少「录入员」，请先为该员工补选此角色。')
  await expect(dialog.getByText('trace-rule-409', { exact: false })).toBeHidden()
  await expect(dialog.getByText('技术详情')).toBeVisible()
  await expect(dialog.getByLabel('规则名称')).toHaveValue('审核必须配套录入')
  await expect(dialog.getByRole('region', { name: '已选必需成员' })).toContainText('录入员')
  await dialog.getByRole('button', { name: '保存约束' }).click()
  const row = page.getByRole('row').filter({ hasText: '审核必须配套录入' })
  await expect(row).toContainText('共现')
  await expect(row).toContainText('拥有审核员时必须同时拥有录入员')
  await hidden(row.getByRole('button', { name: '编辑', exact: true }))
  await hidden(row.getByRole('button', { name: '删除', exact: true }))
  expect(submissions).toEqual(Array.from({ length: 2 }, () => ({
    name: '审核必须配套录入', relation: 'USER_ROLE', type: 'COREQUISITE',
    memberIds: [7], requiredIds: [8],
  })))
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 权限成员可跨应用配置，切换目录不丢已经选择的编号。 */
for (const [type, name] of [['MUTEX', '跨应用互斥'], ['COREQUISITE', '跨应用共现']]) {
  test('TC-R31-O ' + name + '切换目录保留成员与方向', async ({ page }) => {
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

    const dialog = await createRule(page)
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
    await expect(page.getByRole('row').filter({ hasText: name })).toContainText('角色与权限')
    expect(rule.definition).toMatchObject({
      relation: 'ROLE_PERMISSION', type, memberIds: needsCompanion ? [14] : [14, 21],
    })
    if (needsCompanion) expect(rule.definition.requiredIds).toEqual([21])
  })
}

/** 全局管理员也须单独取得读取权限，不能仅凭管理级别显示规则区。 */
test('TC-R31-H 无读取权限时隐藏整个授权约束区域', async ({ page }) => {
  const state = await fixture(page, ['GET /api/roles'])
  await hidden(entry(page))
  expect(state.calls.some(call => call.path === base)).toBe(false)
})

// 独立查看权限足以浏览规则，浏览时不读取角色或权限候选。
test('TC-R31-H 窄屏可读规则并按名称、关系、类型筛选', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await fixture(page, ['GET ' + base])
  const filters = []
  await page.route('**/api/role-constraints?*', route => {
    filters.push(Object.fromEntries(new URL(route.request().url()).searchParams))
    return route.fulfill({
      json: { code: 'OK', data: { types, total: 1, items: [{
        id: 11, definition: { relation: 'USER_ROLE', type: 'MUTEX', name: '师生互斥', memberIds: [7, 8] },
        description: '教师与学生不能同时拥有', memberLabels: { 7: '教师', 8: '学生' },
      }] } },
    })
  })
  await entry(page).click()
  await expect(page.getByText('教师与学生不能同时拥有')).toBeVisible()
  await expect(page.getByRole('button', { name: '新增约束' })).toHaveCount(0)
  await page.getByRole('button', { name: '员工与角色', exact: true }).click()
  await page.getByLabel('约束名称', { exact: true }).fill('师生')
  await page.getByRole('combobox', { name: '约束类型', exact: true }).selectOption('MUTEX')
  await page.getByRole('button', { name: '查询', exact: true }).click()
  await expect.poll(() => filters.at(-1)).toMatchObject({
    page: '0', relation: 'USER_ROLE', keyword: '师生', type: 'MUTEX',
  })
  await page.getByRole('button', { name: '重置', exact: true }).click()
  await expect.poll(() => filters.at(-1)).toEqual({ page: '0', size: '10' })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true)
})

/** 互斥时保留选择，标出冲突成员，调整后恢复可编辑状态。 */
test('TC-R31 员工分配角色失败时直接告知原因，技术信息按需展开', async ({ page }) => {
  await fixture(page, ['GET /api/users', 'GET /api/users/{id}/roles',
    'GET /api/users/{id}/assignable-roles', 'PUT /api/users/{id}/roles'])
  await page.route('**/api/users/2/roles', async route => {
    if (route.request().method() === 'GET') {
      return route.fulfill({ json: { code: 'OK', data: { roles: [], lockedRoleIds: [] } } })
    }
    expect(route.request().postDataJSON().ids).toEqual([7, 8])
    return route.fulfill({
      status: 409,
      json: { code: 'RBAC_CONSTRAINT_VIOLATION', requestId: 'conflict-1',
        message: '不能同时拥有「教师」和「学生」。请取消其中一个角色后重新保存。',
        data: { relation: 'USER_ROLE', conflictIds: [7, 8] } },
    })
  })
  await page.route('**/api/users/2/assignable-roles?*', route => route.fulfill({
    json: { code: 'OK', data: { items: [{ ...roles[0], name: '教师' }, { ...roles[1], name: '学生' }], total: 2 } },
  }))
  await page.getByRole('navigation').getByRole('link', { name: '人员管理', exact: true }).click()
  await page.getByRole('row').filter({ hasText: 'fixture-member' }).getByRole('button', { name: /角色/ }).click()
  const dialog = page.getByRole('dialog')
  const teacher = dialog.getByRole('checkbox', { name: /教师/ })
  const student = dialog.getByRole('checkbox', { name: /学生/ })
  await teacher.check()
  await student.check()
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await dialog.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
  const alert = dialog.getByRole('alert')
  await expect(alert).toContainText('不能同时拥有「教师」和「学生」')
  await expect(alert).toContainText('请取消其中一个角色')
  await expect(teacher).toBeChecked()
  await expect(student).toBeChecked()
  await expect(dialog.locator('.selection-chip.conflict-item')).toHaveCount(2)
  const details = alert.getByText(/请求号 conflict-1/)
  await expect(details).toBeHidden()
  await alert.getByText('技术详情').click()
  await expect(details).toBeVisible()
  await student.uncheck()
  await expect(alert).toHaveCount(0)
  await expect(dialog.locator('.conflict-item')).toHaveCount(0)
})

/** 编辑保留候选页以外的角色，取消删除不提交，确认后回读列表。 */
test('TC-R31-J 编辑与删除约束均按原规则编号提交', async ({ page }, testInfo) => {
  await fixture(page, ['GET ' + base, 'PUT ' + base + '/{id}', 'DELETE ' + base + '/{id}', 'GET /api/roles'])
  const definition = { name: '师生互斥', relation: 'USER_ROLE', type: 'MUTEX', memberIds: [88, 89] }
  let items = [{ id: 11, definition, memberLabels: { 88: '教师', 89: '学生' },
    description: '同一员工不能同时拥有「教师」和「学生」两个角色。' }]
  const requests = []
  await page.route('**/api/role-constraints?*', route => route.fulfill({
    json: { code: 'OK', data: { items, types, total: items.length } },
  }))
  await page.route('**/api/role-constraints/11', route => {
    const method = route.request().method()
    requests.push(method)
    if (method === 'PUT') {
      const update = route.request().postDataJSON()
      expect(update).toEqual({ ...definition, name: '师生身份互斥', requiredIds: [] })
      items[0].definition = update
    } else items = []
    return route.fulfill({ json: { code: 'OK', data: items[0] ?? null } })
  })
  await entry(page).click()
  const row = page.getByRole('row').filter({ hasText: '师生' })
  await expect(row).toContainText('师生互斥')
  await page.screenshot({ path: testInfo.outputPath('constraints.png') })
  await row.getByRole('button', { name: '编辑' }).click()
  const dialog = page.getByRole('dialog')
  await expect(dialog.getByLabel('已选成员')).toContainText('教师')
  await expect(dialog.getByRole('status').filter({ hasText: '规则预览' })).toContainText('学生')
  await dialog.getByLabel('规则名称').fill('师生身份互斥')
  await page.screenshot({ path: testInfo.outputPath('constraint-editor.png') })
  await dialog.getByRole('button', { name: '保存约束' }).click()
  await expect(row).toContainText('师生身份互斥')
  await row.getByRole('button', { name: '删除' }).click()
  await dialog.getByRole('button', { name: '取消' }).click()
  expect(requests).toEqual(['PUT'])
  await row.getByRole('button', { name: '删除' }).click()
  await dialog.getByRole('button', { name: '确认删除' }).click()
  await expect(page.getByText('还没有授权约束。')).toBeVisible()
  expect(requests).toEqual(['PUT', 'DELETE'])
})
