import { workbench } from './workbench.fixture.mjs'
import { expect } from '@playwright/test'

const people = [
  { id: 2, username: 'fixture-member', name: '测试下级', departmentId: 1,
    phone: null, departmentName: '测试部门', enabled: true, writable: true, roles: [] },
  { id: 3, username: 'outside-member', name: '范围外员工', departmentId: 9,
    phone: '13900000123', departmentName: '其他部门', enabled: true, writable: false, roles: [] },
]

const departments = [
  { id: 1, parentId: null, name: '测试部门', type: 'DEPARTMENT', directUsers: 1, totalUsers: 1,
    canCreate: false, canEdit: false, canDelete: false },
]

const selfPermissions = [
  { id: 90, systemId: 1, systemCode: 'rbac', systemName: '权限管理系统', systemEnabled: true,
    parentId: null, type: 'MENU', login: true, code: 'rbac.login', name: '登录RBAC',
    sources: [{ roleId: 7, roleCode: 'fixture-role', roleName: '测试角色', roleEnabled: true }] },

]

const targetPermissions = [
  { id: 92, systemId: 1, systemCode: 'rbac', systemName: '权限管理系统', systemEnabled: true,
    parentId: null, type: 'BUTTON', login: false, code: 'rbac.users.read', name: '查询人员', navigationMenu: 'rbac.workspace',
    sources: [{ roleId: 7, roleCode: 'fixture-role', roleName: '测试角色', roleEnabled: true }] },
  ...[
    [93, 'rbac.departments.tree.read', '查看部门树'],
    [94, 'rbac.users.permissions.read', '查看人员有效权限'],
    [95, 'rbac.users.roles.candidates.read', '查询可授予角色'],
  ].map(([id, code, name]) => ({
    id, code, name, systemId: 1, systemCode: 'rbac', systemName: '权限管理系统', systemEnabled: true,
    parentId: null, type: 'BUTTON', login: false,
    navigationMenu: code === 'rbac.departments.tree.read' ? 'rbac.workspace' : undefined,
    sources: [{ roleId: 7, roleCode: 'fixture-role', roleName: '测试角色', roleEnabled: true }],
  })),
]

const rbac = { id: 1, code: 'rbac', name: '权限管理系统', enabled: true, connectionStatus: 'CONNECTED' }
const stoppedCourse = { id: 2, code: 'course', name: '课程系统', enabled: false, connectionStatus: 'PENDING' }
const stoppedRole = { roleId: 8, roleCode: 'course-role', roleName: '课程角色', roleEnabled: false }
function response(permissions, applications, extraRoles = []) {
  // 已授角色列举员工持有的角色，继承来的父角色仅出现在权限来源中。
  const assigned = permissions.flatMap(item => item.sources).map(source => ({
    roleId: source.assignedRoleId ?? source.roleId,
    roleName: source.assignedRoleName ?? source.roleName,
    roleEnabled: source.roleEnabled,
  }))
  const roles = new Map([...assigned, ...extraRoles].map(role => [role.roleId, role]))
  return { permissions, applications, roles: [...roles.values()] }
}

/** 执行正式Vue页面，HTTP仅用虚构夹具；未授权的请求直接记为越权测试失败。 */
async function fixture(page, grants, {
  selfPermissionItems = selfPermissions,
  targetPermissionItems = targetPermissions,
  permissionStatus = 200,
  managementLevel = 5,
  roleConflict = false,
} = {}) {
  const state = { calls: [], denied: [], errors: [], created: [], roleWrites: [] }
  const initialRole = { id: 7, code: 'fixture-initial-role', name: '实验初始角色',
    type: 'GLOBAL_CUSTOM', enabled: true }
  let selectedRoles = []
  const user = { id: 1, username: 'fixture-reader', name: '测试操作员', enabled: true,
    departmentId: 1, departmentName: '测试部门', managementLevel, globalScope: managementLevel === 5 }
  const routes = () => grants.map((grant) => {
    const [method, path] = grant.split(' ')
    return { method, path }
  })
  page.on('pageerror', (error) => state.errors.push(error.message))
  await page.route('**/api/**', async (route) => {
    const request = route.request()
    const { pathname: path } = new URL(request.url())
    const method = request.method()
    state.calls.push({ method, path, body: method === 'POST' ? request.postDataJSON() : undefined })
    if (path === '/api/auth/login') {
      await route.fulfill({ json: { code: 'OK', data: {
        token: 'personnel-render-fixture', user: { ...user, routes: routes() }, expiresIn: 3600,
      } } })
      return
    }
    if (path === '/api/me/workbench') {
      await route.fulfill({ json: { code: 'OK', data: workbench } })
      return
    }
    if (path === '/api/me') {
      await route.fulfill({ json: { code: 'OK', data: { user: { ...user, routes: routes() } } } })
      return
    }
    if (path === '/api/me/permissions') {
      await route.fulfill({ json: { code: 'OK', data: response(selfPermissionItems, [rbac, stoppedCourse], [stoppedRole]) } })
      return
    }
    const template = path.replace(/\/users\/\d+/g, '/users/{id}')
      .replace(/\/permissions\/\d+/g, '/permissions/{id}')
    if (!grants.includes(method + ' ' + template)) {
      state.denied.push({ method, path })
      await route.fulfill({ status: 403, json: { code: 'PERMISSION_DENIED', message: '未授权的夹具请求' } })
      return
    }
    if (path === '/api/departments/tree') {
      await route.fulfill({ json: { code: 'OK', data: departments } })
      return
    }
    if (path === '/api/users' && method === 'GET') {
      const created = state.created.map(({ password, roleIds, ...profile }) => ({
        ...profile, phone: profile.phone ?? null, departmentName: '测试部门', writable: true, roles: selectedRoles,
      }))
      const items = [...people, ...created]
      await route.fulfill({ json: { code: 'OK', data: { items, total: items.length } } })
      return
    }
    if (path === '/api/users' && method === 'POST') {
      expect(request.postDataJSON()).toMatchObject({ departmentId: 1 })
      const { password, phone, ...profile } = request.postDataJSON()
      const created = { id: 99, ...profile, enabled: true, roleIds: [] }
      state.created.push({ ...created, password, phone })
      await route.fulfill({ status: 201, json: { code: 'OK', data: created } })
      return
    }
    if (path === '/api/users/99/assignable-roles' && method === 'GET') {
      await route.fulfill({ json: { code: 'OK', data: { items: [initialRole], total: 1 } } })
      return
    }
    if (path === '/api/users/99/roles') {
      const { password, phone, position, ...profile } = state.created.at(-1)
      if (method === 'PUT') {
        const body = request.postDataJSON()
        state.roleWrites.push(body)
        if (roleConflict && state.roleWrites.length === 1) {
          selectedRoles = [initialRole]
          await route.fulfill({ status: 409, json: {
            code: 'USER_ROLES_CHANGED', message: '角色已被其他操作修改，请重新读取后再保存',
          } })
          return
        }
        selectedRoles = body.ids.includes(initialRole.id) ? [initialRole] : []
        const roleIds = selectedRoles.map(role => role.id)
        await route.fulfill({ json: { code: 'OK', data: { ...profile, roleIds } } })
        return
      }
      const roleIds = selectedRoles.map(role => role.id)
      await route.fulfill({ json: { code: 'OK', data: {
        user: { ...profile, roleIds }, roles: selectedRoles, lockedRoleIds: [],
      } } })
      return
    }
    if (/^\/api\/users\/\d+\/permissions$/.test(path)) {
      if (permissionStatus !== 200) {
        await route.fulfill({ status: permissionStatus,
          json: permissionStatus === 403
            ? { code: 'PERMISSION_DENIED', message: '测试人员权限读取被拒绝' }
            : { code: 'INTERNAL_ERROR', message: '测试服务器读取失败' } })
        return
      }
      await route.fulfill({ json: { code: 'OK', data: response(targetPermissionItems, [rbac]) } })
      return
    }
    throw Error('夹具缺少已授权的响应：' + method + ' ' + path)
  })
  await page.goto('/login')
  await page.getByLabel('工号或手机号', { exact: true }).fill('fixture-reader')
  await page.getByLabel('登录密码', { exact: true }).fill('fixture-only-password')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '工作台', exact: true })).toBeVisible()
  return state
}

export { fixture }
