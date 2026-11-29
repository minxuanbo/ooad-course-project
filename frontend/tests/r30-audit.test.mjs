import test from 'node:test'
import assert from 'node:assert/strict'
import { createApiClient } from './helpers/api-client.mjs'

test('TC-R30 API unwraps the envelope and exposes business error and request ID', async () => {
  let response = {
    ok: true,
    status: 200,
    text: async () => JSON.stringify({ code: 'OK', data: null, requestId: 'one' }),
  }
  const run = createApiClient(async () => response, '')
  assert.equal(await run("api('/auth/logout','POST')"), null)
  response = {
    ok: false,
    status: 403,
    text: async () =>
      JSON.stringify({
        code: 'MANAGEMENT_SCOPE_DENIED',
        message: '范围外',
        data: null,
        requestId: 'two',
      }),
  }
  await assert.rejects(
    run("api('/users')"),
    (e) => e.code === 'MANAGEMENT_SCOPE_DENIED' && e.requestId === 'two' && e.status === 403,
  )
  response = { ok: true, status: 200, text: async () => '[]' }
  await assert.rejects(run("api('/users')"), /格式/)
})

test('TC-R30 实际请求403后刷新本人能力，撤销菜单入口与按钮可用资格', async () => {
  const calls = []
  const run = createApiClient(async (path) => {
    calls.push(path)
    const denied = path.includes('/roles/2/permissions')
    const data = path === '/api/me' ? { user: { id: 1, globalScope: true, routes: [] } } : []
    return {
      ok: !denied,
      status: denied ? 403 : 200,
      text: async () =>
        JSON.stringify({
          code: denied ? 'PERMISSION_DENIED' : 'OK',
          message: '权限已变化',
          data,
          requestId: 'denied-request',
        }),
    }
  })
  run(
    "session.me={user:{id:1,globalScope:true,routes:[{method:'PUT',path:'/api/roles/{id}/permissions'}]}}",
  )
  assert.equal(run("canRoute('PUT','/roles/{id}/permissions',true)"), true)
  await assert.rejects(
    run("api('/roles/2/permissions','PUT',{ids:[7]})"),
    (error) => error.status === 403 && error.requestId === 'denied-request',
  )
  assert.equal(run("canRoute('PUT','/roles/{id}/permissions',true)"), false)
  assert.deepEqual(calls, ['/api/roles/2/permissions', '/api/me'])
})
