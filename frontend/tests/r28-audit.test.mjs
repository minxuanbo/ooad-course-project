import { readFileSync } from 'node:fs'
import vm from 'node:vm'
import test from 'node:test'
import assert from 'node:assert/strict'
import { createApiClient } from './helpers/api-client.mjs'

test('TC-R28 navigation uses effective permissions and server-confirmed log scope', async () => {
  let denied = false
  const calls = []
  const run = createApiClient(async (path) => {
    calls.push(path)
    const status = path.includes('/authorization-logs') && denied ? 403 : 200
    const data =
      path === '/api/me'
        ? {
            user: {
              id: 1,
              globalScope: !denied,
              routes: [
                { method: 'GET', path: '/api/authorization-logs' },
                { method: 'GET', path: '/api/users' },
              ],
            },
          }
        : { items: [] }
    return {
      ok: status === 200,
      status,
      text: async () =>
        JSON.stringify({
          code: status === 200 ? 'OK' : 'MANAGEMENT_SCOPE_DENIED',
          data,
        }),
    }
  }, '')
  await run('refreshSession()')
  assert.equal(run("canRoute('GET','/authorization-logs',true)"), true)
  assert.equal(run("canRoute('GET','/users')"), true)
  assert.equal(run("canRoute('POST','/roles',true)"), false)
  denied = true
  await run('refreshSession()')
  assert.equal(run("canRoute('GET','/authorization-logs',true)"), false)
  assert.equal(run("canRoute('GET','/users')"), true)
  denied = false
  await run('refreshSession()')
  assert.equal(run("canRoute('GET','/authorization-logs',true)"), true)
  run("setToken('')")
  assert.equal(run("canRoute('GET','/users')"), false)
  assert(
    !calls.includes('/api/me/permissions'),
    '导航只读取一次最新实际路由，不再读取未使用的权限编码',
  )
  assert(
    !calls.some((path) => path.includes('/authorization-logs')),
    '能力已由本人接口返回，不应额外查询日志探测入口',
  )
})

test('TC-R28 permitted department login reaches the shell without entering logs', async () => {
  const routes = []
  const context = vm.createContext({
    ref: (value) => ({ value }),
    useRouter: () => ({ replace: async (path) => routes.push(path) }),
    api: async () => ({ token: 'manager-token' }),
    setToken() {},
    refreshSession: async () => {},
    can: () => false,
  })
  const source = readFileSync(new URL('../src/pages/Login.vue', import.meta.url), 'utf8')
    .match(/<script setup>([\s\S]*?)<\/script>/)[1]
    .replace(/^import .*$/gm, '')
  vm.runInContext(source, context)
  await vm.runInContext('login()', context)
  assert.deepEqual(routes, ['/'])
})
