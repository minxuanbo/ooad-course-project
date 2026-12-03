import test from 'node:test'
import assert from 'node:assert/strict'
import { createApiClient } from './helpers/api-client.mjs'

const identity = { user: { id: 1, routes: [{ method: 'GET', path: '/api/users' }] } }

/** 用真实客户端接受最新的登录资格结论，业务权限的拒绝仍按原有流程处理。 */
function identityResponse(status) {
  return {
    ok: status === 200,
    status,
    text: async () => JSON.stringify({
      code: { 200: 'OK', 401: 'UNAUTHENTICATED', 403: 'MANAGEMENT_ACCESS_DENIED' }[status],
      data: status === 200 ? identity : null,
    }),
  }
}

test('TC-R32 最新本人请求确认登录资格已撤销后清理旧会话', async () => {
  let status = 200
  const run = createApiClient(async () => identityResponse(status))
  await run('refreshSession()')
  assert.equal(run("canRoute('GET', '/users')"), true)

  status = 403
  await assert.rejects(run('refreshSession()'), { code: 'MANAGEMENT_ACCESS_DENIED' })

  assert.equal(run('session.token'), '')
  assert.equal(run('session.me'), null)
})

for (const status of [401, 403]) {
  test(`TC-R32 过期本人响应 ${status} 不能清理新的有效会话`, async () => {
    let release
    let resolveStart
    const started = new Promise((resolve) => { resolveStart = resolve })
    let reads = 0
    const run = createApiClient(async () => {
      if (++reads === 1) {
        return new Promise((resolve) => {
          release = resolve
          resolveStart()
        })
      }
      return identityResponse(200)
    })

    const previous = run('refreshSession()')
    await started
    await run('refreshSession()')
    release(identityResponse(status))
    await assert.rejects(previous, { status })

    assert.equal(run('session.token'), 'current')
    assert.equal(run("canRoute('GET', '/users')"), true)
  })
}
