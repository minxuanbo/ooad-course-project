import test from 'node:test'
import assert from 'node:assert/strict'
import { workspace } from './workspaces.fixture.mjs'

test('TC-R06 工作台只请求本人入口，不查询组织或全局日志', async () => {
  const calls = []
  const page = workspace('Home', async path => {
    calls.push(path)
    return { applications: [{ code: 'rbac' }], historyAvailable: false, recent: [] }
  })
  await page.run('load()')
  assert.deepEqual(calls, ['/me/workbench?page=0&size=6'])
  assert.equal(page.run('result.value.applications[0].code'), 'rbac')
  assert.equal(page.run('busy.value'), false)
})
