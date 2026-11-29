import { test } from '@playwright/test'

const loginPath = '/api/auth/login'

const identityPath = '/api/me'

const overviewPath = '/api/overview'

const activityPath = '/api/authorization-logs'

const departmentPath = '/api/departments'

const logoutPath = '/api/auth/logout'

/** 只替换HTTP响应；登录、Vue挂载、路由切换和Teleport均执行正式页面代码。 */
async function fixture(page, { holdIdentity = false, failOverview = false } = {}) {
  const calls = []
  const errors = []
  page.renderErrors = errors
  let token = '', sessions = 0, releaseIdentity
  const identityGate = new Promise((resolve) => { releaseIdentity = resolve })
  const user = {
    id: 1, username: 'fixture-admin', name: '测试管理员', enabled: true,
    departmentId: 1, departmentName: '测试总公司', globalScope: true, managementLevel: 5,
    routes: [overviewPath, activityPath, departmentPath].map((path) => ({ method: 'GET', path })),
  }
  page.on('pageerror', (error) => errors.push(error.message))
  page.on('console', (message) => {
    if (/Vue warn|Teleport|TypeError|ReferenceError/.test(message.text()))
      errors.push(message.text().split('\n')[0])
  })
  await page.route('**/api/**', async (route) => {
    const request = route.request(), path = new URL(request.url()).pathname
    calls.push({ path, method: request.method() })
    let data = null
    if (path === loginPath && request.method() === 'POST') {
      token = 'render-fixture-' + ++sessions
      data = { token, user, expiresIn: 43200 }
    } else if (path === logoutPath && request.method() === 'POST') {
      token = ''
    } else {
      if (!token || request.headers().authorization !== 'Bearer ' + token) {
        await route.fulfill({ status: 401, json: { code: 'SESSION_INVALID', message: '测试身份失效' } })
        return
      }
      if (path === identityPath) {
        if (holdIdentity) await identityGate
        data = { user }
      } else if (path === overviewPath) {
        if (failOverview) {
          await route.fulfill({ status: 500, json: { code: 'INTERNAL_ERROR', message: '测试统计暂不可用' } })
          return
        }
        data = {
          departmentId: 1, departmentName: '测试总公司', totalUsers: 4,
          enabledUsers: 3, disabledUsers: 1, totalDepartments: 1, distribution: [],
        }
      } else if (path === activityPath) {
        data = { items: [], total: 0, hasMore: false, systems: [] }
      } else if (path === departmentPath) {
        data = [{ id: 1, name: '测试总公司', type: 'HEADQUARTERS', parentId: null,
          directUsers: 4, totalUsers: 4, canCreate: false, canEdit: false, canDelete: false }]
      } else throw Error('渲染夹具未声明接口：' + path)
    }
    await route.fulfill({ status: 200, json: { code: 'OK', data } })
  })
  return { calls, errors, releaseIdentity }
}

/** 必须从实际登录表单进入，不能预置token后直达工作区绕过挂载过程。 */
async function submitLogin(page) {
  await page.getByLabel('工号或手机号', { exact: true }).fill('fixture-admin')
  await page.getByLabel('登录密码', { exact: true }).fill('fixture-only-password')
  await page.getByRole('button', { name: '登录', exact: true }).click()
}

export { identityPath, overviewPath, fixture, submitLogin }
