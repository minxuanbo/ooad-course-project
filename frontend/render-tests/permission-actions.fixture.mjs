import { expect } from '@playwright/test'

const people = [
  { id: 2, username: 'fixture-member', name: '测试下级', departmentId: 1,
    departmentName: '测试部门', enabled: true, writable: true,
    roles: [{ id: 7, name: '测试角色', enabled: true }] },
  { id: 3, username: 'fixture-peer', name: '测试受保护人员', departmentId: 1,
    departmentName: '测试部门', enabled: true, writable: false, roles: [] },
]

const role = { id: 7, code: 'fixture-role', name: '测试角色', enabled: true, type: 'GLOBAL_CUSTOM' }
const departmentRole = {
  id: 8, code: 'fixture-department-role', name: '测试部门角色', enabled: true,
  type: 'DEPARTMENT_CUSTOM',
}

const scopedOrganization = [
  { id: 10, parentId: null, name: '测试总公司', type: 'HEADQUARTERS', directUsers: 0, totalUsers: 2 },
  { id: 1, parentId: 10, name: '测试部门', type: 'DEPARTMENT', directUsers: 1, totalUsers: 1 },
  { id: 11, parentId: 1, name: '测试下级项目', type: 'PROJECT', directUsers: 0, totalUsers: 0 },
  { id: 2, parentId: 10, name: '其他部门', type: 'DEPARTMENT', directUsers: 1, totalUsers: 1 },
]

const permission = { id: 9, parentId: null, name: '测试菜单', code: 'fixture.menu',
  type: 'MENU', enabled: true, children: [] }

/** 执行正式Vue页面，HTTP仅用虚构夹具；未授予的请求直接记为越权测试失败。 */
async function fixture(page, grants, {
  revokeStatus = false, localScope = false, roleCatalog = [role], revokeRoleDefinition = false,
} = {}) {
  const state = {
    calls: [], denied: [], errors: [], revoked: false, roleDefinitionRevoked: false,
    people: structuredClone(people), createdRoles: [], departmentRuleChanges: [],
  }
  if (localScope) {
    Object.assign(state.people[1], {
      name: '测试范围外人员', username: 'fixture-outside', departmentId: 2, departmentName: '其他部门',
    })
  }
  const user = { id: 1, username: 'fixture-reader', name: '测试操作员', enabled: true,
    departmentId: 1, departmentName: '测试部门', managementLevel: localScope ? 3 : 5,
    globalScope: !localScope }
  const routes = () => grants.filter((grant) => !state.revoked || !grant.startsWith('PATCH '))
    .map((grant) => { const [method, path] = grant.split(' '); return { method, path } })
  page.on('pageerror', (error) => state.errors.push(error.message))
  await page.route('**/api/**', async (route) => {
    const request = route.request()
    const { pathname: path, searchParams: query } = new URL(request.url())
    const method = request.method()
    state.calls.push({ method, path, query })
    let data
    if (path === '/api/auth/login') {
      data = { token: 'permission-render-fixture', user: { ...user, routes: routes() }, expiresIn: 3600 }
    } else if (path === '/api/me') data = { user: {
      ...user, routes: routes(), managementLevel: state.roleDefinitionRevoked ? 4 : user.managementLevel,
    } }
    else {
      const template = path.replace(/\/(users|roles|permissions|departments)\/\d+/g, '/$1/{id}')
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
      } else if (revokeRoleDefinition && method === 'PATCH' && template === '/api/roles/{id}') {
        state.roleDefinitionRevoked = true
        await route.fulfill({
          status: 403, json: { code: 'MANAGEMENT_SCOPE_DENIED', message: '测试中的定义资格已撤销' },
        })
        return
      } else if (path === '/api/users') {
        const departmentId = query.get('departmentId')
        const items = state.people.filter((item) => !departmentId || item.departmentId === Number(departmentId))
        data = { items, total: items.length }
      }
      else if (path === '/api/overview') data = { departmentId: 1, departmentName: '测试总公司',
        totalUsers: 2, enabledUsers: 2, disabledUsers: 0, totalDepartments: 2,
        distribution: [{ id: 2, name: '测试下级部门', totalUsers: 2 }] }
      else if (/\/users\/\d+\/roles$/.test(path)) {
        const target = state.people.find((item) => path === `/api/users/${item.id}/roles`)
        if (method === 'PUT') {
          const { ids } = request.postDataJSON()
          expect(target.writable).toBe(true)
          expect(ids).toContain(role.id)
          target.roles = [role, departmentRole].filter((item) => ids.includes(item.id))
        }
        data = {
          roles: target.roles,
          lockedRoleIds: target.roles.some((item) => item.id === role.id) ? [role.id] : [],
        }
      }
      else if (path === '/api/users/2/assignable-roles') data = { items: [departmentRole], total: 1 }
      else if (path === '/api/departments' || path === '/api/departments/tree') {
        const departments = localScope ? scopedOrganization : [
          { id: 1, parentId: null, name: '测试部门', type: 'DEPARTMENT', directUsers: 2, totalUsers: 2 },
        ]
        data = departments.map((department) => ({
          ...department, canCreate: false, canEdit: false, canDelete: false,
        }))
      }
      else if (template === '/api/departments/{id}' && method === 'PATCH') {
        const departmentId = Number(path.split('/').at(-1))
        state.departmentRuleChanges.push({ departmentId, ...request.postDataJSON() })
        await route.fulfill({ status: 204 })
        return
      }
      else if (path === '/api/roles' && method === 'POST') {
        data = { ...request.postDataJSON(), id: 100 + state.createdRoles.length, enabled: true }
        state.createdRoles.push(data)
      }
      else if (path === '/api/roles') {
        const type = query.get('type')
        const owner = query.get('ownerDepartmentId')
        const policyDepartment = Number(query.get('availableToDepartmentId'))
        const showAvailable = query.get('policyAllowed') !== 'false'
        const items = [...roleCatalog, ...state.createdRoles].filter((item) => {
          if ((type && item.type !== type) || (owner && item.ownerDepartmentId !== Number(owner))) return false
          if (!policyDepartment) return true
          const recorded = state.departmentRuleChanges.findLast(
            (change) => change.roleId === item.id && change.departmentId === policyDepartment,
          )
          return item.type === 'DEPARTMENT_CUSTOM' &&
            (recorded?.roleAllowed ?? (item.ownerDepartmentId === policyDepartment)) === showAvailable
        })
        data = { items, total: items.length }
      }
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

/** 从当前部门节点进入员工名单，保持页面和名单操作区独立。 */
async function openDepartmentMembers(page, name) {
  await page.getByRole('navigation').getByRole('link', { name: '部门管理', exact: true }).click()
  await page.getByRole('list', { name: '部门目录节点' }).getByText(name, { exact: true }).click()
  await page.getByRole('region', { name, exact: true }).getByRole('button', { name: '查看员工', exact: true }).click()
  return page.getByRole('dialog', { name: `${name} · 员工名单`, exact: true })
}

export { role, permission, fixture, disabled, openDepartmentMembers }
