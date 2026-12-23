import { workbench } from './workbench.fixture.mjs'
import { expect } from '@playwright/test'

/** 只替换HTTP，界面真实执行登录、分页、弹窗、权限按钮和提交。 */
async function setup(page, mode = 'admin') {
  const state = { rows: [{ id: 1, code: 'rbac', name: 'RBAC权限管理', enabled: true }], writes: [], errors: [], calls: [] }
  const active = (row) => row.enabled
  const grants = mode === 'login' ? [] : ['GET /api/systems/page']
  const administrator = ['admin', 'direct', 'rename'].includes(mode)
  if (administrator) grants.push('POST /api/systems', 'PATCH /api/systems/{id}', 'DELETE /api/systems/{id}')
  if (mode === 'create-only') grants.push('POST /api/systems')
  if (mode === 'direct') grants.push('GET /api/systems/{id}/configuration')
  if (mode === 'delete' || mode === 'rename') grants.push('DELETE /api/systems/{id}/registration')
  grants.push('POST /api/auth/login')
  const user = { id: 1, username: 'application-fixture', name: '测试管理员', departmentId: 1,
    departmentName: '测试总公司', managementLevel: mode === 'rename' ? 4 : 5, globalScope: true,
    routes: grants.map((grant) => { const [method, path] = grant.split(' '); return { method, path } }) }
  page.on('pageerror', (error) => state.errors.push(error.message))
  await page.route('**/api/**', async (route) => {
    const request = route.request(), url = new URL(request.url()), path = url.pathname, method = request.method()
    state.calls.push(method + ' ' + path)
    let data, status = 200
    if (path === '/api/auth/login') data = { token: 'application-fixture-token', user, expiresIn: 3600 }
    else if (path === '/api/me/workbench') data = workbench
    else if (path === '/api/me') data = { user }
    else if (method === 'GET' && path === '/api/systems/page') {
      const pageNumber = Number(url.searchParams.get('page') || 0), size = Number(url.searchParams.get('size') || 20)
      const q = (url.searchParams.get('q') || '').toLowerCase(), enabled = url.searchParams.get('enabled')
      const rows = state.rows.filter((row) => (row.code + row.name).toLowerCase().includes(q) &&
        (enabled === null || String(active(row)) === enabled))
      data = { items: rows.slice(pageNumber * size, (pageNumber + 1) * size), total: rows.length, page: pageNumber, size }
    } else {
      expect(administrator).toBe(true)
      const body = method === 'DELETE' ? null : request.postDataJSON()
      state.writes.push({ method, path, body })
      if (method === 'POST') {
        data = { id: state.rows.length + 1, ...body, enabled: true }
        state.rows.push(data); status = 201
      } else {
        data = state.rows.find((row) => path === '/api/systems/' + row.id)
        Object.assign(data, method === 'DELETE' ? { enabled: false } : body)
      }
    }
    await route.fulfill({ status, json: { code: 'OK', data } })
  })
  await page.goto('/login')
  await page.getByLabel('工号或手机号', { exact: true }).fill('application-fixture')
  await page.getByLabel('登录密码', { exact: true }).fill('fixture-only-password')
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('heading', { name: '工作台', exact: true })).toBeVisible()
  return state
}

export { setup }
