import { test, expect } from '@playwright/test'

const people = [
  { id: 2, username: 'fixture-member', name: '测试下级', departmentId: 1,
    departmentName: '测试部门', enabled: true, writable: true,
    roles: [{ id: 7, name: '测试角色', enabled: true }] },
  { id: 3, username: 'fixture-peer', name: '测试受保护人员', departmentId: 1,
    departmentName: '测试部门', enabled: true, writable: false, roles: [] },
]

const role = { id: 7, code: 'fixture-role', name: '测试角色', enabled: true, type: 'GLOBAL_CUSTOM' }

const permission = { id: 9, parentId: null, name: '测试菜单', code: 'fixture.menu',
  type: 'MENU', enabled: true, children: [] }

/** 执行正式Vue页面，HTTP仅用虚构夹具；未授予的请求直接记为越权测试失败。 */
async function fixture(page, grants, { revokeStatus = false } = {}) {
  const state = { calls: [], denied: [], errors: [], revoked: false, people: structuredClone(people) }
  const user = { id: 1, username: 'fixture-reader', name: '测试操作员', enabled: true,
    departmentId: 1, departmentName: '测试部门', managementLevel: 5, globalScope: true }
  const routes = () => grants.filter((grant) => !state.revoked || !grant.startsWith('PATCH '))
    .map((grant) => { const [method, path] = grant.split(' '); return { method, path } })
  page.on('pageerror', (error) => state.errors.push(error.message))
  await page.route('**/api/**', async (route) => {
    const request = route.request(), path = new URL(request.url()).pathname, method = request.method()
    state.calls.push({ method, path })
    let data
    if (path === '/api/auth/login') {
      data = { token: 'permission-render-fixture', user: { ...user, routes: routes() }, expiresIn: 3600 }
    } else if (path === '/api/me') data = { user: { ...user, routes: routes() } }
    else {
      const template = path.replace(/\/(users|roles|permissions)\/\d+/g, '/$1/{id}')
      if (!grants.includes(method + ' ' + template)) {
        state.denied.push({ method, path })
        await route.fulfill({ status: 403, json: { code: 'PERMISSION_DENIED', message: '未授权的夹具请求' } })
        return
      }
      if (method === 'PATCH' && path.endsWith('/status')) {
        if (revokeStatus) {
          state.revoked = true
          await route.fulfill({ status: 403, json: { code: 'PERMISSION_DENIED', message: '测试权限已撤销' } })
          return
        }
        const body = request.postDataJSON()
        expect(body).toEqual({ enabled: false })
        state.people.find((item) => path === `/api/users/${item.id}/status`).enabled = false
        data = null
      } else if (path === '/api/users') data = { items: state.people, total: state.people.length }
      else if (path === '/api/overview') data = { departmentId: 1, departmentName: '测试总公司',
        totalUsers: 2, enabledUsers: 2, disabledUsers: 0, totalDepartments: 2,
        distribution: [{ id: 2, name: '测试下级部门', totalUsers: 2 }] }
      else if (/\/users\/\d+\/roles$/.test(path))
        data = { roles: state.people.find((item) => path === `/api/users/${item.id}/roles`).roles,
          lockedRoleIds: [7] }
      else if (path === '/api/departments') data = [{ id: 1, parentId: null, name: '测试部门',
        type: 'DEPARTMENT', directUsers: 2, totalUsers: 2,
        canCreate: false, canEdit: false, canDelete: false }]
      else if (path === '/api/roles') data = { items: [role], total: 1 }
      else if (/\/roles\/\d+\/permissions$/.test(path)) data = { ids: [9], items: [permission] }
      else if (path === '/api/permissions/tree') data = [permission]
      else if (/\/permissions\/\d+\/apis$/.test(path))
        data = { ids: [11], items: [{ id: 11, method: 'GET', path: '/fixture', enabled: true }] }
      else if (path === '/api/api-resources')
        data = { items: [{ id: 11, method: 'GET', path: '/fixture', enabled: true }], total: 1 }
      else throw Error('夹具缺少已授权的响应：' + method + ' ' + path)
    }
    await route.fulfill({ status: 200, json: { code: 'OK', data } })
  })
  await page.goto('/login')
  await page.getByLabel('工号或手机号', { exact: true }).fill('fixture-reader')
  await page.getByLabel('登录密码', { exact: true }).fill('fixture-only-password')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  if (grants.includes('GET /api/overview')) await expect(page.locator('.overview-metric')).toHaveCount(4)
  else await expect(page.getByRole('heading', { name: '已进入权限管理工作区', exact: true })).toBeVisible()
  return state
}

/** 无权按钮必须真实disabled，原生点击也不能打开弹窗或发起新请求。 */
async function disabled(button) {
  await expect(button).toBeVisible()
  await expect(button).toBeDisabled()
  await button.evaluate((element) => element.click())
}

export { role, permission, fixture, disabled }
