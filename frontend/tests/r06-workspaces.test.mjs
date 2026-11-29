import test from 'node:test'
import assert from 'node:assert/strict'
import { workspace } from './workspaces.fixture.mjs'

test('TC-R06 仅授予查询人员时仍可读取列表，不隐式要求查看部门树权限', async () => {
  const calls = []
  const page = workspace('Users', async (path) => {
    calls.push(path)
    return { items: [{ id: 1 }], total: 1 }
  })
  page.run("canRoute = (method, path) => path === '/users'")
  await page.run('load(0)')
  assert.equal(page.run('rows.value.length'), 1)
  assert.equal(page.run('departments.value.length'), 0)
  assert.ok(calls.every((path) => path.startsWith('/users?')))
})
