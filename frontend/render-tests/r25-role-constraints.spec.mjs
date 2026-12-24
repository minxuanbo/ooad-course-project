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
test('TC-R25-H 授权约束入口遵守实际读取和管理范围', async ({ page }) => {
  const state = await fixture(page, ['GET /api/roles', 'GET ' + base], { localScope: true })
  await hidden(entry(page))
  expect(state.calls.some(call => call.path === base)).toBe(false)
})

/** 共现可从角色候选选主成员和必需成员，写入冲突保留草稿。 */
test('TC-R25-I 共现选择、失败回显、保存回读和权限控制', async ({ page }) => {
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
    memberIds: [7], requiredIds: [8], scope: 'ALL', scopeIds: [],
  })))
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 权限成员可跨应用配置，切换目录不丢已经选择的编号。 */
for (const [type, name] of [['MUTEX', '跨应用互斥'], ['COREQUISITE', '跨应用共现']]) {
  test('TC-R25-O ' + name + '切换目录保留成员与方向', async ({ page }) => {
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
test('TC-R25-H 无读取权限时隐藏整个授权约束区域', async ({ page }) => {
  const state = await fixture(page, ['GET /api/roles'])
  await hidden(entry(page))
  expect(state.calls.some(call => call.path === base)).toBe(false)
})

// 独立查看权限足以浏览规则，浏览时不读取角色或权限候选。
test('TC-R25-H 窄屏可读规则并按名称、关系、类型筛选', async ({ page }) => {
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
test('TC-R25 员工分配角色失败时直接告知原因，技术信息按需展开', async ({ page }) => {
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
test('TC-R25-J 编辑与删除约束均按原规则编号提交', async ({ page }, testInfo) => {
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
      expect(update).toEqual({ ...definition, name: '师生身份互斥', requiredIds: [], scope: 'ALL', scopeIds: [] })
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

/** 覆盖选择范围、提交和回读，保留页面既有的候选接口与会话权限检查。 */
async function scopedRules(page, grants, initial = []) {
  const state = await fixture(page, [
    'GET ' + base, 'POST ' + base, 'PUT ' + base + '/{id}', 'GET /api/roles', ...grants,
  ], { roleCatalog: [{ id: 7, name: '系统管理员', code: 'admin' }, roles[1], { id: 2, name: '复核员', code: 'review' }] })
  const updates = []
  let items = initial
  await page.route('**/api/role-constraints?*', route => route.fulfill({
    json: { code: 'OK', data: { items, types, total: items.length } },
  }))
  async function write(route) {
    const definition = route.request().postDataJSON()
    updates.push(definition)
    items = [{ id: 12, definition, description: '最多只能有一项。',
      memberLabels: { 7: '新增人员', 8: '导入人员' }, scopeLabels: { 7: '系统管理员', 8: '录入员' } }]
    await route.fulfill({ json: { code: 'OK', data: items[0] } })
  }
  await page.route('**/api/role-constraints', write)
  await page.route('**/api/role-constraints/12', write)
  return { updates, state }
}

/** 角色编号与权限编号可以相同，排除角色不会影响权限互斥组。 */
test('TC-R25-UI 排除管理员后保存互斥权限，编辑时可改为仅指定角色', async ({ page }, testInfo) => {
  const { updates, state } = await scopedRules(page, ['GET /api/permissions/tree'])
  await page.route('**/api/permissions/tree*', route => route.fulfill({
    json: { code: 'OK', data: [
      { id: 7, name: '新增人员', code: 'user.add', type: 'BUTTON', enabled: true, children: [] },
      { id: 8, name: '导入人员', code: 'user.import', type: 'BUTTON', enabled: true, children: [] },
    ] },
  }))
  const form = await createRule(page)
  await form.getByLabel('规则名称').fill('人员录入互斥')
  await form.getByLabel('规则类型').selectOption('MUTEX')
  await form.getByLabel('约束关系').selectOption('ROLE_PERMISSION')
  const mode = form.getByRole('combobox', { name: '适用范围', exact: true })
  await expect(mode).toHaveValue('ALL')
  await expect(mode.locator('option')).toHaveCount(3)
  await mode.selectOption('EXCLUDE')
  const choices = form.getByRole('button', { name: '选为成员', exact: true })
  await choices.first().click()
  await choices.first().click()
  await form.getByRole('button', { name: '保存约束' }).click()
  await expect(form.getByRole('alert')).toContainText('请选择要排除的角色')
  expect(updates).toHaveLength(0)
  await form.getByRole('checkbox', { name: /系统管理员/ }).check()
  await expect(form.getByLabel('已选范围')).toContainText('系统管理员')
  await expect(form.getByLabel('已选成员')).toContainText('新增人员')
  await page.screenshot({ path: testInfo.outputPath('exclude-role.png') })
  await form.getByRole('button', { name: '保存约束' }).click()
  const row = page.getByRole('row').filter({ hasText: '人员录入互斥' })
  await expect(row).toContainText('排除')
  await expect(row).toContainText('系统管理员 #7')
  expect(updates[0]).toMatchObject({ scope: 'EXCLUDE', scopeIds: [7], memberIds: [7, 8] })
  await row.getByRole('button', { name: '编辑' }).click()
  const edit = page.getByRole('dialog')
  await expect(edit.getByRole('checkbox', { name: /系统管理员/ })).toBeChecked()
  await edit.getByRole('combobox', { name: '适用范围', exact: true }).selectOption('INCLUDE')
  await expect(edit.getByRole('checkbox', { name: /系统管理员/ })).not.toBeChecked()
  await edit.getByRole('checkbox', { name: /录入员/ }).check()
  await edit.getByRole('button', { name: '保存约束' }).click()
  await expect(row).toContainText('录入员')
  expect(updates[1]).toMatchObject({ scope: 'INCLUDE', scopeIds: [8], memberIds: [7, 8] })
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 部门选择展示路径，切换关系时不会提交此前选中的人员或部门。 */
test('TC-R25-UI 选择员工或部门及下级，切换关系清空范围', async ({ page }, testInfo) => {
  await page.setViewportSize({ width: 390, height: 844 })
  const { updates, state } = await scopedRules(page, [
    'GET /api/users', 'GET /api/departments/tree', 'GET /api/permissions/tree',
  ])
  await page.route('**/api/departments/tree', route => route.fulfill({
    json: { code: 'OK', data: [
      { id: 1, parentId: null, name: '总公司' },
      { id: 2, parentId: 1, name: '技术部' },
      { id: 3, parentId: 2, name: '接入组' },
    ] },
  }))
  const dialog = await createRule(page)
  const mode = dialog.getByRole('combobox', { name: '适用范围', exact: true })
  await mode.selectOption('INCLUDE')
  await dialog.getByRole('checkbox', { name: /测试下级/ }).check()
  await expect(dialog.getByLabel('已选范围')).toContainText('fixture-member')
  await dialog.getByLabel('约束关系').selectOption('ROLE_PERMISSION')
  await expect(mode).toHaveValue('ALL')
  // 同一个 2 号分别对应员工、角色和部门，不能复用上一个目录的名称或选择。
  await mode.selectOption('INCLUDE')
  await dialog.getByRole('checkbox', { name: /复核员/ }).check()
  await expect(dialog.getByLabel('已选范围')).toContainText('复核员')
  await expect(dialog.getByLabel('已选范围')).not.toContainText('测试下级')
  await dialog.getByLabel('约束关系').selectOption('USER_ROLE')
  await dialog.getByLabel('规则名称').fill('部门角色限制')
  await dialog.getByLabel('规则类型').selectOption('MUTEX')
  await mode.selectOption('DEPARTMENT')
  await dialog.getByRole('checkbox', { name: /技术部/ }).first().check()
  await expect(dialog.getByLabel('已选范围')).toContainText('总公司 / 技术部')
  await expect(dialog.getByLabel('已选范围')).not.toContainText('复核员')
  await expect(dialog.getByLabel('已选范围')).not.toContainText('测试下级')
  await expect(dialog.getByText(/包含.*下级/).first()).toBeVisible()
  await page.screenshot({ path: testInfo.outputPath('department-mobile.png') })
  expect(await dialog.evaluate(node => node.querySelector('.modal-body').scrollWidth <=
    node.querySelector('.modal-body').clientWidth)).toBe(true)
  const choices = dialog.getByRole('button', { name: '选为成员', exact: true })
  await choices.first().click()
  await choices.first().click()
  await dialog.getByRole('button', { name: '保存约束' }).click()
  await expect(dialog).toHaveCount(0)
  expect(updates[0]).toMatchObject({ scope: 'DEPARTMENT', scopeIds: [2], memberIds: [7, 8] })
  expect(state.denied).toEqual([])
  expect(state.errors).toEqual([])
})

/** 目录不可见时可保留已有范围，编辑其他字段不能把限定规则改为全局规则。 */
test('TC-R25-UI 无人员读取权时不请求人员目录，保留员工范围编号', async ({ page }) => {
  const definition = { name: '指定员工互斥', relation: 'USER_ROLE', type: 'MUTEX',
    memberIds: [7, 8], scope: 'INCLUDE', scopeIds: [311] }
  const rule = { id: 12, definition, description: '最多只能选一个角色。', memberLabels: { 7: '审核员', 8: '录入员' } }
  const { updates, state } = await scopedRules(page, [], [rule])
  await entry(page).click()
  const row = page.getByRole('row').filter({ hasText: '指定员工互斥' })
  await expect(row).toContainText('员工 #311')
  await row.getByRole('button', { name: '编辑' }).click()
  const dialog = page.getByRole('dialog')
  await expect(dialog.getByLabel('已选范围')).toContainText('员工 #311')
  await dialog.getByLabel('规则名称').fill('保留已选员工')
  await dialog.getByRole('button', { name: '保存约束' }).click()
  await expect(dialog).toHaveCount(0)
  expect(updates[0]).toMatchObject({ scope: 'INCLUDE', scopeIds: [311] })
  expect(state.denied).toEqual([])
})

/** 人员选择只按页访问授权目录，排除项不会因搜索或翻页消失。 */
test('TC-R25-UI 跨页排除员工后回显姓名并在 64 人上限处阻止继续选择', async ({ page }) => {
  const definition = { name: '排除范围', relation: 'USER_ROLE', type: 'MUTEX',
    memberIds: [7, 8], scope: 'EXCLUDE', scopeIds: Array.from({ length: 62 }, (_, index) => index + 11) }
  const { updates } = await scopedRules(page, ['GET /api/users'], [{ id: 12, definition }])
  const pages = []
  await page.route('**/api/users?*', route => {
    const params = new URL(route.request().url()).searchParams
    pages.push(Object.fromEntries(params))
    const offset = Number(params.get('page')) * Number(params.get('size'))
    const items = Array.from({ length: 5 }, (_, index) => {
      const id = index + offset + 1
      return { id, name: '验收员工' + id, username: 'scope-' + id }
    })
    return route.fulfill({ json: { code: 'OK', data: { items, total: 10 } } })
  })
  await entry(page).click()
  await page.getByRole('button', { name: '编辑', exact: true }).click()
  const dialog = page.getByRole('dialog')
  const picker = dialog.getByRole('region', { name: '适用对象' })
  await picker.getByRole('checkbox', { name: /scope-1$/ }).check()
  await picker.getByRole('button', { name: '下一页' }).click()
  await picker.getByRole('checkbox', { name: /scope-6$/ }).check()
  await expect(picker.getByRole('checkbox', { name: /scope-7$/ })).toBeDisabled()
  await expect(picker.getByLabel('已选范围')).toContainText('验收员工1')
  expect(pages.map(p => p.page)).toEqual(['0', '1'])
  await dialog.getByRole('button', { name: '保存约束' }).click()
  const row = page.getByRole('row').filter({ hasText: '排除范围' })
  await row.locator('summary').click()
  await expect(row).toContainText('验收员工6')
  expect(updates[0].scopeIds).toEqual([...definition.scopeIds, 1, 6])
})
