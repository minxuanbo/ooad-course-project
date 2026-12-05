import test from 'node:test'
import assert from 'node:assert/strict'
import { editor } from './management.fixture.mjs'

test('TC-R15 锁定现有角色无法删除，其他角色可以调整并保留锁定项提交', async () => {
  let saved
  const page = editor(async (path, method, body) => {
    if (method === 'PUT') {
      saved = body.ids
      return {}
    }
    if (path === '/users/1/roles') {
      return {
        roles: [{ id: 7, name: '锁定角色' }, { id: 9, name: '可调整角色' }],
        lockedRoleIds: [7],
      }
    }
    return { items: [], total: 0 }
  }, { kind: 'roles' })
  await page.run('loadInitial()')
  page.run('toggle(7, false); toggle(9, false)')
  assert.deepEqual([...page.run('selected.value')], [7])
  await page.run('save()')
  await page.run('save()')
  assert.deepEqual([...saved], [7])
})
