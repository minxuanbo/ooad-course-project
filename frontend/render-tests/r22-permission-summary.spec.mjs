import { workbench } from './workbench.fixture.mjs'
import { test, expect } from '@playwright/test'

const systems = [{ id: 1, name: 'RBAC权限管理系统' }, { id: 2, name: '课程项目管理系统' }]
const trees = {
  1: [{ id: 10, systemId: 1, name: 'RBAC菜单', code: 'shared.menu', type: 'MENU', enabled: true, children: [] }],
  2: [{ id: 21, systemId: 2, name: '课程菜单', code: 'shared.menu', type: 'MENU', enabled: true, children: [
    { id: 22, systemId: 2, name: '已停用课程按钮', code: 'course.disabled', type: 'BUTTON', enabled: false, children: [] },
    { id: 23, systemId: 2, name: '编辑课程', code: 'course.edit', type: 'BUTTON', enabled: true, children: [] },
  ] }],
}

/** 登录实际Vue，只替换HTTP为多系统夹具，不连接正式数据库。 */
async function setup(page, { selected = [10, 21, 22] } = {}) {
  const state = { ids: [...selected], writes: [], errors: [], failCourse: false, holdCourse: false, releaseCourse: null }
  const routes = ['GET /api/roles', 'GET /api/roles/{id}/permissions', 'PUT /api/roles/{id}/permissions',
    'GET /api/permissions/tree', 'GET /api/systems'].map(value => {
    const [method, path] = value.split(' '); return { method, path }
  })
  const user = { id: 1, name: '测试管理员', managementLevel: 5, globalScope: true, routes }
  page.on('pageerror', error => state.errors.push(error.message))
  await page.route('**/api/**', async route => {
    const request = route.request(), url = new URL(request.url()), path = url.pathname
    let data
    if (path === '/api/auth/login') data = { token: 'permission-summary-fixture', user, expiresIn: 3600 }
    else if (path === '/api/me/workbench') data = workbench
    else if (path === '/api/me') data = { user }
    else if (path === '/api/roles') data = { items: [{ id: 7, code: 'summary-role', name: '测试跨系统角色', enabled: true, type: 'GLOBAL_CUSTOM' }], total: 1 }
    else if (path === '/api/roles/7/permissions') {
      if (request.method() === 'PUT') {
        const ids = request.postDataJSON().ids
        state.writes.push([...ids])
        if (ids.includes(22)) {
          await route.fulfill({ status: 400, json: { code: 'INVALID_ARGUMENT', message: '不能授予已停用的权限。' } })
          return
        }
        state.ids = ids
      }
      data = { roleId: 7, ids: state.ids }
    } else if (path === '/api/systems') data = systems
    else if (path === '/api/permissions/tree') {
      const id = url.searchParams.get('systemId')
      if (id === '2' && state.holdCourse) await new Promise(resolve => { state.releaseCourse = resolve })
      if (id === '2' && state.failCourse) {
        await route.fulfill({ status: 500, json: { code: 'READ_FAILED', message: '测试系统读取失败' } }); return
      }
      data = trees[id]
    } else throw Error('夹具不允许额外请求：' + path)
    await route.fulfill({ json: { code: 'OK', data } })
  })
  await page.goto('/login')
  await page.getByLabel('工号或手机号', { exact: true }).fill('summary-fixture')
  await page.getByLabel('登录密码', { exact: true }).fill('fixture-only-password')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await page.getByRole('navigation').getByRole('link', { name: '角色与权限', exact: true }).click()
  await page.getByRole('button', { name: '配置权限', exact: true }).click()
  await expect(page.getByRole('dialog').locator('.candidate-list')).toBeVisible()
  return state
}

/** 停用项仍在原授权中，整组提交被拒后可在原草稿中移除该项再保存。 */
test('TC-R22 切换系统和搜索保留草稿，含停用项时整组拒绝，移除后可保存', async ({ page }) => {
  const state = await setup(page), dialog = page.getByRole('dialog'), summary = dialog.locator('.selected-summary')
  await expect(summary).toContainText('当前系统已选 1 项')
  await expect(summary).toContainText('RBAC菜单')
  await expect(summary).not.toContainText('ID 21')
  await dialog.getByRole('combobox', { name: '所属系统', exact: true }).selectOption('2')
  await expect(summary).toContainText('当前系统已选 2 项')
  await expect(summary).toContainText('已停用课程按钮')
  await expect(summary).not.toContainText('RBAC菜单')
  await dialog.getByLabel('搜索候选', { exact: true }).fill('编辑课程')
  const candidates = dialog.getByRole('list', { name: '候选权限树' })
  await expect(candidates.getByRole('checkbox')).toHaveCount(2)
  await expect(candidates.getByRole('checkbox', { name: /课程菜单/ })).toBeChecked()
  await expect(summary).toContainText('课程菜单')
  await candidates.getByRole('checkbox', { name: /编辑课程/ }).check()
  await dialog.getByRole('button', { name: '移除ID 21', exact: true }).click()
  await expect(summary).toContainText('当前系统已选 2 项')
  await dialog.getByRole('combobox', { name: '所属系统', exact: true }).selectOption('1')
  await expect(summary).toContainText('当前系统已选 1 项')
  await expect(summary).not.toContainText('课程')
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await expect(dialog).toContainText('将保存完整的 3 项关联')
  await dialog.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
  await expect(dialog).toContainText('权限分配失败')
  expect(state.writes).toHaveLength(1)
  expect(state.writes[0].toSorted((a, b) => a - b)).toEqual([10, 22, 23])
  expect(state.ids).toEqual([10, 21, 22])
  await dialog.getByRole('combobox', { name: '所属系统', exact: true }).selectOption('2')
  await expect(summary).toContainText('编辑课程')
  await dialog.getByRole('button', { name: '移除ID 22', exact: true }).click()
  await expect(summary).toContainText('当前系统已选 1 项')
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await dialog.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  expect(state.writes).toHaveLength(2)
  expect(state.ids.toSorted((a, b) => a - b)).toEqual([10, 23])
  expect(state.errors).toEqual([])
})

/** 两应用菜单编码相同，搜索没有结果和清空全部授权都不能改变另一项的身份。 */
test('TC-R22 同码菜单按应用区分，空搜索保留草稿，撤销确认后重新打开为空', async ({ page }) => {
  const state = await setup(page, { selected: [10, 21] })
  const dialog = page.getByRole('dialog')
  const summary = dialog.locator('.selected-summary')
  await expect(summary).toContainText('RBAC菜单')
  await dialog.getByLabel('搜索候选', { exact: true }).fill('不存在的菜单')
  await expect(dialog.locator('.candidate-list')).toContainText('没有匹配权限')
  await expect(summary).toContainText('当前系统已选 1 项')
  await dialog.getByRole('button', { name: '移除ID 10', exact: true }).click()
  await expect(summary).toContainText('当前系统已选 0 项')
  await dialog.getByRole('combobox', { name: '所属系统', exact: true }).selectOption('2')
  await expect(summary).toContainText('课程菜单')
  await dialog.getByRole('button', { name: '移除ID 21', exact: true }).click()
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await expect(dialog).toContainText('将撤销全部关联')
  expect(state.writes).toEqual([])
  await dialog.getByRole('button', { name: '确认撤销全部关联', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  expect(state.writes).toEqual([[]])
  await page.getByRole('button', { name: '配置权限', exact: true }).click()
  await expect(summary).toContainText('当前系统已选 0 项')
  await dialog.getByRole('combobox', { name: '所属系统', exact: true }).selectOption('2')
  await expect(summary).toContainText('当前系统已选 0 项')
  expect(state.errors).toEqual([])
})

/** 未加载或失败不能把旧系统的标签算给新系统，也不能伪装成已选零项。 */
test('TC-R22 当前系统摘要区分读取中、失败与真实空选，重试不丢授权', async ({ page }) => {
  const state = await setup(page, { selected: [21, 23] }), dialog = page.getByRole('dialog'), summary = dialog.locator('.selected-summary')
  await expect(summary).toContainText('当前系统已选 0 项')
  await expect(summary).not.toContainText('ID 21')
  state.holdCourse = true; state.failCourse = true
  await dialog.getByRole('combobox', { name: '所属系统', exact: true }).selectOption('2')
  await expect(summary).toContainText('正在读取当前系统已选权限')
  await expect(summary).not.toContainText('已选 0 项')
  await expect.poll(() => Boolean(state.releaseCourse)).toBe(true)
  state.releaseCourse()
  await expect(summary).toContainText('当前系统已选权限暂不可用')
  await expect(summary).not.toContainText('已选 0 项')
  state.holdCourse = false; state.failCourse = false
  await dialog.getByRole('button', { name: '重试候选', exact: true }).click()
  await expect(summary).toContainText('当前系统已选 2 项')
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await dialog.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  expect(state.writes).toEqual([[21, 23]])
  expect(state.errors).toEqual([])
})

/** 快速来回切换时，晚到的前一个系统响应不能覆盖当前摘要和勾选集合。 */
test('TC-R22 系统晚响应不能把其他系统权限回填当前摘要', async ({ page }) => {
  const state = await setup(page, { selected: [10, 21] })
  const dialog = page.getByRole('dialog'), summary = dialog.locator('.selected-summary')
  await expect(summary).toContainText('当前系统已选 1 项')
  state.holdCourse = true
  await dialog.getByRole('combobox', { name: '所属系统', exact: true }).selectOption('2')
  await expect.poll(() => Boolean(state.releaseCourse)).toBe(true)
  await dialog.getByRole('combobox', { name: '所属系统', exact: true }).selectOption('1')
  await expect(summary).toContainText('当前系统已选 1 项')
  const response = page.waitForResponse(r => new URL(r.url()).searchParams.get('systemId') === '2')
  state.releaseCourse(); await (await response).finished()
  await expect(summary).toContainText('当前系统已选 1 项')
  await expect(summary).not.toContainText('课程菜单')
  await dialog.getByRole('button', { name: '保存完整集合', exact: true }).click()
  await dialog.getByRole('button', { name: '确认保存完整集合', exact: true }).click()
  await expect(dialog).toHaveCount(0)
  expect(state.writes).toEqual([[10, 21]])
  expect(state.errors).toEqual([])
})
