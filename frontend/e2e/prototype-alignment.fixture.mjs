import { expect, test } from '@playwright/test'
import { createRequire } from 'node:module'
import { fileURLToPath } from 'node:url'

const require = createRequire(import.meta.url)

const { createDemoModel, DEMO_PASSWORD } = require('../../prototype/model.js')

const directory = fileURLToPath(new URL('../../.local/ui-prototype-alignment-20261124/', import.meta.url))

/** 仅供页面渲染的168人虚构夹具，不连接部署环境或冒充真实业务回归。 */
async function preview(page, allowed = null, eventOverride = null) {
  const model = createDemoModel()
  model.login('admin', DEMO_PASSWORD)
  const requests = []
  const logDetails = new Map()
  const types = { 公司: 'HEADQUARTERS', 分公司: 'COMPANY', 部门: 'DEPARTMENT', 项目: 'PROJECT' }
  const inverse = Object.fromEntries(Object.entries(types).map(([name, code]) => [code, name]))
  const role = (item) => ({ ...item, managementLevel: item.authorityLevel })
  const permissions = () => {
    const nodes = model.resources({ systemId: 1 }).permissions
    const append = (parentId) =>
      nodes
        .filter((node) => node.parentId === parentId)
        .map((node) => ({ ...node, children: append(node.id) }))
    return append(null)
  }
  await page.route('**/api/**', async (route) => {
    const request = route.request(),
      url = new URL(request.url()),
      path = url.pathname.slice(4),
      method = request.method()
    requests.push({ path, method, query: url.searchParams })
    let data = null
    try {
      const body = request.postDataJSON()
      if (path === '/me')
        data = {
          user: {
            id: 1,
            username: 'admin',
            name: '系统管理员',
            departmentId: 1,
            departmentName: '总公司',
            globalScope: true,
            managementLevel: 5,
            routes: model
              .apis({ size: 100 })
              .items.concat({ method: 'GET', path: '/api/authorization-logs/{id}' })
              .filter((item) => !allowed || allowed.includes(item.method + ' ' + item.path))
              .map((item) => ({ method: item.method, path: item.path })),
          },
        }
      else if (path === '/overview') {
        const value = model.overview()
        data = {
          departmentName: value.scope.name,
          totalUsers: value.total,
          enabledUsers: value.enabled,
          disabledUsers: value.disabled,
          totalDepartments: value.departments,
          distribution: value.branches.map((item) => ({
            ...item,
            totalUsers: item.total,
            directUsers: model.list({ departmentId: item.id, departmentScope: 'DIRECT' }).total,
          })),
        }
      } else if (path === '/departments' && method === 'GET')
        data = model.departments().map((item) => ({
          ...item,
          type: types[item.type],
          canEdit: item.canRename,
          directUsers: item.direct,
          totalUsers: item.total,
        }))
      else if (path === '/departments' && method === 'POST')
        data = model.createDepartment({ ...body, type: inverse[body.type] })
      else if (/^\/departments\/\d+$/.test(path))
        data =
          method === 'DELETE'
            ? model.deleteDepartment(Number(path.split('/')[2]))
            : model.renameDepartment(Number(path.split('/')[2]), body.name)
      else if (path === '/users')
        data = model.list({
          departmentId: url.searchParams.get('departmentId') || undefined,
          departmentScope: url.searchParams.get('departmentScope') || 'SUBTREE',
          roleId: url.searchParams.has('roleId')
            ? Number(url.searchParams.get('roleId'))
            : undefined,
          q: url.searchParams.get('q') || '',
          enabled: url.searchParams.get('enabled') || '',
          page: Number(url.searchParams.get('page') || 0),
          size: Number(url.searchParams.get('size') || 20),
        })
      else if (path === '/systems')
        data = [{ id: 1, code: 'rbac', name: 'RBAC权限管理系统', enabled: true }]
      else if (path === '/permissions/tree') data = permissions()
      else if (/^\/permissions\/\d+\/apis$/.test(path)) {
        const id = Number(path.split('/')[2])
        const result =
          method === 'PUT' ? model.savePermissionApis(id, body.ids) : model.permissionApis(id)
        const apis = result.apis || []
        data = { ids: apis.map((item) => item.id), items: apis }
      } else if (/^\/permissions\/\d+$/.test(path))
        data = model.patchPermission(Number(path.split('/')[2]), body)
      else if (path === '/api-resources')
        data = model.apis({
          q: url.searchParams.get('q') || '',
          page: Number(url.searchParams.get('page') || 0),
          size: Number(url.searchParams.get('size') || 20),
        })
      else if (path === '/roles' && method === 'GET') {
        const result = model.roles({
          q: url.searchParams.get('q') || '',
          enabled: url.searchParams.get('enabled') || '',
          page: Number(url.searchParams.get('page') || 0),
          size: 20,
        })
        data = { ...result, items: result.items.map(role) }
      } else if (path === '/roles' && method === 'POST') data = role(model.createRole(body))
      else if (/^\/roles\/\d+\/permissions$/.test(path)) {
        const id = Number(path.split('/')[2])
        const result =
          method === 'PUT' ? model.saveRolePermissions(id, body.ids) : model.rolePermissions(id)
        data = { ids: result.permissions.map((item) => item.id), items: result.permissions }
      } else if (/^\/roles\/\d+$/.test(path))
        data = role(model.patchRole(Number(path.split('/')[2]), body))
      else if (path === '/authorization-logs') {
        const limit = Number(url.searchParams.get('limit') || 12)
        const result = model.logs({
          limit: limit === 5 ? 6 : limit,
          cursor: url.searchParams.get('cursor') || null,
        })
        data = {
          ...result,
          items: result.items
            .slice(0, limit)
            .map((item, index) => ({
              ...item,
              appCode: 'rbac',
              ...(index === 0 ? eventOverride : {}),
            })),
          systems: [{ id: 1, code: 'rbac', name: 'RBAC权限管理系统', enabled: true }],
        }
        for (const entry of data.items) logDetails.set(String(entry.id), entry)
      } else if (method === 'GET' && /^\/authorization-logs\/\d+$/.test(path)) {
        data = logDetails.get(path.split('/').at(-1))
        if (!data) throw Error('日志详情应来自已返回的列表')
      } else throw Error('未定义的界面夹具：' + method + ' ' + path)
      await route.fulfill({
        status: method === 'POST' ? 201 : 200,
        contentType: 'application/json',
        body: JSON.stringify({ code: 'OK', data }),
      })
    } catch (error) {
      await route.fulfill({
        status: error.status || 500,
        contentType: 'application/json',
        body: JSON.stringify({
          code: error.code || 'UI_FIXTURE_ERROR',
          message: error.message,
          data: null,
        }),
      })
    }
  })
  await page.addInitScript(() => sessionStorage.setItem('rbacToken', 'ui-render-fixture'))
  return { model, requests }
}

/** 确认模态在当前视口居中且没有贴住边缘。 */
async function expectCenteredDialog(page, dialog) {
  await expect(dialog).toBeInViewport({ ratio: 1 })
  const box = await dialog.boundingBox()
  const viewport = page.viewportSize()
  expect(Math.abs(box.x + box.width / 2 - viewport.width / 2)).toBeLessThanOrEqual(1)
  expect(Math.abs(box.y + box.height / 2 - viewport.height / 2)).toBeLessThanOrEqual(1)
}

export { directory, expectCenteredDialog, preview }
