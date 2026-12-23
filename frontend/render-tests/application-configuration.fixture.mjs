import { workbench } from './workbench.fixture.mjs'
import { expect } from '@playwright/test'

/** 真实界面操作隔离 HTTP 夹具，记录角色建立与配置保存。 */
async function setup(page, mode = 'admin') {
  const grants = [
    ['GET', '/api/systems/page'],
    ['GET', '/api/systems/{id}/configuration'],
  ]
  if (mode !== 'reader') {
    grants.push(
      ['PUT', '/api/roles/{id}/permissions'],
      ['POST', '/api/systems/{id}/configuration/import'],
      ['POST', '/api/systems/{id}/configuration/save'],
    )
    if (mode !== 'no-role-create') grants.push(['POST', '/api/roles'])
  }
  const user = {
    id: 1, username: 'fixture', name: '示例管理员', managementLevel: 5, globalScope: true,
    routes: grants.map(([method, path]) => ({ method, path })),
  }
  const system = {
    id: 2, code: 'documents', name: '文档系统',
    enabled: true,
  }
  const plan = {
    baseFingerprint: 'a'.repeat(64),
    entryUrl: null,
    loginPermissionCode: mode === 'tree' ? 'ENTER_DOC' : 'LOGIN',
    apis: mode === 'new' ? [] : [{ method: 'GET', path: '/documents', enabled: true }],
    permissions: [
      { code: 'LOGIN', name: '登录应用', type: 'BUTTON', parentCode: null, enabled: true, apiKeys: [] },
      { code: 'DOC_MENU', name: '文档管理', type: 'MENU', parentCode: null, enabled: true, apiKeys: ['GET /documents'] },
      { code: 'DOC_READ', name: '查询文档', type: 'BUTTON', parentCode: 'DOC_MENU', enabled: true, apiKeys: ['GET /documents'] },
    ],
    roleGrants: [{ roleId: 3, permissionCodes: mode === 'new' ? [] : ['LOGIN', 'DOC_MENU', 'DOC_READ'] }],
  }
  if (mode === 'new') {
    plan.permissions.splice(1)
    plan.permissions[0].type = 'MENU'
  }
  if (mode === 'unregistered') plan.loginPermissionCode = null
  if (mode === 'legacy-login') {
    plan.permissions[0].type = 'MENU'
    plan.permissions[1].parentCode = 'LOGIN'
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
    writes: [], roleCreates: [], roleReadFailures: 0, previews: [],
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
    } else if (path === '/api/systems/2/configuration' && method === 'GET') {
      if (mode === 'role-reload-failure' && state.roleCreates.length && !state.roleReadFailures) {
        state.roleReadFailures++
        await route.fulfill({ status: 500, json: { code: 'INTERNAL_ERROR', message: '配置暂时无法读取' } })
        return
      }
      data = { system: state.system, plan: state.plan, roles }
    } else if (path === '/api/systems/3/configuration' && method === 'GET') {
      const otherSystem = { ...state.system, id: 3, code: 'reports', name: '报表系统' }
      data = { system: otherSystem, plan: state.plan, roles }
    } else if (path.endsWith('/configuration/import') && method === 'POST') {
      state.previews.push(request.postDataJSON())
      data = {
        apis: [
          { method: 'GET', path: '/documents', enabled: true },
          { method: 'GET', path: '/documents/{id}', enabled: true },
        ],
      }
    } else if (path.endsWith('/configuration/save') && method === 'POST') {
      const body = request.postDataJSON()
      state.writes.push(body)
      if (mode === 'stale' || body.plan.baseFingerprint !== state.plan.baseFingerprint) {
        await route.fulfill({
          status: 409,
          json: { code: 'APPLICATION_CONFIGURATION_STALE', message: '配置已变化，请重新读取配置' },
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
