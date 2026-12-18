import { workbench } from './workbench.fixture.mjs'
import { expect } from '@playwright/test'

/** 通过真实 Vue 操作本地 HTTP 夹具，记录角色建立、目录保存与可选诊断。 */
async function setup(page, mode = 'admin') {
  const grants = [
    ['GET', '/api/systems/page'],
    ['GET', '/api/systems/{id}/onboarding'],
  ]
  if (mode !== 'reader') {
    grants.push(
      ['PATCH', '/api/systems/{id}'],
      ['DELETE', '/api/systems/{id}'],
      ['PUT', '/api/roles/{id}/permissions'],
      ['POST', '/api/systems/{id}/onboarding/import'],
      ['POST', '/api/systems/{id}/onboarding/complete'],
    )
    if (mode !== 'new') grants.push(['POST', '/api/systems/{id}/onboarding/check'])
    if (mode !== 'no-role-create') grants.push(['POST', '/api/roles'])
  }
  const user = {
    id: 1, username: 'fixture', name: '示例管理员', managementLevel: 5, globalScope: true,
    routes: grants.map(([method, path]) => ({ method, path })),
  }
  const enabled = mode === 'enabled' || mode === 'disable-stale'
  const system = {
    id: 2, code: 'documents', name: '文档系统',
    enabled, connectionStatus: enabled ? 'CONNECTED' : 'PENDING',
  }
  const plan = {
    baseFingerprint: 'a'.repeat(64),
    entryUrl: null,
    loginPermissionCode: mode === 'new' ? null : mode === 'tree' ? 'ENTER_DOC' : 'LOGIN',
    apis: mode === 'new' ? [] : [{ method: 'GET', path: '/documents', enabled: true }],
    permissions: mode === 'new' ? [] : [
      { code: 'LOGIN', name: '登录应用', type: 'BUTTON', parentCode: null, enabled: true, apiKeys: [] },
      { code: 'DOC_MENU', name: '文档管理', type: 'MENU', parentCode: null, enabled: true, apiKeys: ['GET /documents'] },
      { code: 'DOC_READ', name: '查询文档', type: 'BUTTON', parentCode: 'DOC_MENU', enabled: true, apiKeys: ['GET /documents'] },
    ],
    operations: [],
    roleGrants: [{ roleId: 3, permissionCodes: mode === 'new' ? [] : ['LOGIN', 'DOC_MENU', 'DOC_READ'] }],
  }
  if (mode === 'legacy-login') {
    plan.permissions[0].type = 'MENU'
    plan.permissions[1].parentCode = 'LOGIN'
    plan.permissions.push({ code: 'OTHER', name: '备用入口', type: 'BUTTON', parentCode: null, enabled: true, apiKeys: [] })
  }
  if (mode === 'tree') {
    plan.permissions.push({
      ...plan.permissions.shift(),
      code: 'ENTER_DOC',
    })
    plan.permissions.find(item => item.code === 'DOC_READ').type = 'API'
    plan.roleGrants[0].permissionCodes = []
  }
  const roles = [{ id: 3, code: 'employee', name: '员工', type: 'SYSTEM_BUILTIN', enabled: true }]
  const state = {
    writes: [], roleCreates: [], roleReadFailures: 0, checks: [], previews: [], statuses: [],
    errors: [], unexpected: [], system, plan,
  }
  page.on('pageerror', (error) => state.errors.push(error.message))
  await page.route('**/api/**', async (route) => {
    const request = route.request()
    const path = new URL(request.url()).pathname
    const method = request.method()
    let data, status = 200
    if (path === '/api/auth/login') {
      data = { token: 'fixture-token', user, expiresIn: 3600 }
    } else if (path === '/api/me/workbench') {
      data = workbench
    } else if (path === '/api/me') {
      if (mode === 'refresh-failure' && state.writes.length) {
        await route.fulfill({ status: 500, json: { code: 'INTERNAL_ERROR', message: '身份刷新暂不可用' } })
        return
      }
      data = { user }
    } else if (path === '/api/systems/page') {
      data = { items: [state.system], total: 1, page: 0, size: 20 }
    } else if (path === '/api/roles' && method === 'POST' && mode !== 'no-role-create' && mode !== 'reader') {
      const body = request.postDataJSON()
      state.roleCreates.push(body)
      const role = { ...body, id: roles.at(-1).id + 1, enabled: true }
      roles.push(role)
      state.plan = {
        ...state.plan,
        entryUrl: mode === 'role-create-conflict' ? 'https://remote.example.com' : state.plan.entryUrl,
        baseFingerprint: String(state.roleCreates.length).repeat(64),
        roleGrants: [...state.plan.roleGrants, { roleId: role.id, permissionCodes: [] }],
      }
      status = 201
      data = role
    } else if (path === '/api/systems/2/onboarding' && method === 'GET') {
      if (mode === 'role-reload-failure' && state.roleCreates.length && !state.roleReadFailures) {
        state.roleReadFailures++
        await route.fulfill({ status: 500, json: { code: 'INTERNAL_ERROR', message: '配置暂时无法读取' } })
        return
      }
      data = { system: state.system, plan: state.plan, roles }
    } else if (path === '/api/systems/3/onboarding' && method === 'GET') {
      const otherSystem = { ...state.system, id: 3, code: 'reports', name: '报表系统' }
      data = { system: otherSystem, plan: state.plan, roles }
    } else if (path === '/api/systems/2' && ['PATCH', 'DELETE'].includes(method)) {
      const body = method === 'PATCH' ? request.postDataJSON() : null
      state.statuses.push({ method, body })
      if (method === 'PATCH' && mode === 'invalid-enable') {
        await route.fulfill({
          status: 400,
          json: { code: 'ONBOARDING_INVALID', requestId: 'fixture-config-request',
            message: '请在「菜单与权限」中选择登录资格；请为受控操作关联已启用的权限和接口' },
        })
        return
      }
      state.system.enabled = method === 'PATCH'
      state.system.connectionStatus = state.system.enabled ? 'CONNECTED' : 'PENDING'
      state.plan.baseFingerprint = String(state.statuses.length).repeat(64)
      data = { ...state.system }
      if (mode === 'disable-stale') state.system.name = '远端更名'
    } else if (path.endsWith('/onboarding/import') && method === 'POST') {
      state.previews.push(request.postDataJSON())
      data = {
        operations: [
          { operationId: 'listDocuments', method: 'GET', path: '/documents', requiresPermission: true, permissionRoles: [] },
          { operationId: 'readDocument', method: 'GET', path: '/documents/{id}', requiresPermission: true, permissionRoles: [] },
        ],
      }
    } else if (path.endsWith('/onboarding/check') && method === 'POST') {
      state.checks.push(request.postDataJSON())
      const active = state.system.enabled && state.system.connectionStatus === 'CONNECTED'
      data = {
        configurationValid: true, errors: [],
        protocolChecks: [{
          code: 'LOGIN', status: active ? 'PASS' : 'PENDING',
          message: active ? '应用登录成功' : '当前应用未启用。启用后可重新诊断。',
          httpStatus: active ? 200 : 403,
        }],
      }
    } else if (path.endsWith('/onboarding/complete') && method === 'POST') {
      const body = request.postDataJSON()
      state.writes.push(body)
      if (mode === 'stale' || body.plan.baseFingerprint !== state.plan.baseFingerprint) {
        await route.fulfill({
          status: 409,
          json: { code: 'ONBOARDING_STALE', message: '配置已变化，请重新读取配置' },
        })
        return
      }
      state.plan = { ...body.plan, baseFingerprint: 'b'.repeat(64) }
      data = { system: state.system, plan: state.plan, roles }
    } else {
      state.unexpected.push(method + ' ' + path)
      await route.fulfill({ status: 404, json: { code: 'FIXTURE_UNEXPECTED_ROUTE', message: path } })
      return
    }
    await route.fulfill({ status, json: { code: 'OK', data } })
  })
  await page.goto('/login')
  await page.getByLabel('工号或手机号', { exact: true }).fill('fixture')
  await page.getByLabel('登录密码', { exact: true }).fill('fixture-password')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await page.getByRole('navigation').getByRole('link', { name: '应用管理', exact: true }).click()
  return state
}

async function openConfiguration(page, mode = 'admin') {
  const state = await setup(page, mode)
  await page.getByRole('button', { name: '配置应用', exact: true }).click()
  await expect(page.getByRole('heading', { name: '文档系统', exact: true })).toBeVisible()
  return state
}

export { setup, openConfiguration }
