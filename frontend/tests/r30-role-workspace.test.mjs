import test from 'node:test'
import assert from 'node:assert/strict'
import { workspace } from './role-workspace.fixture.mjs'

test('TC-R30 启停遇到403保留确认目标并禁重复写，重置清除筛选', async () => {
  let writes = 0
  const run = workspace(async (path, method) => {
    if (method === 'PATCH') {
      writes++
      throw Object.assign(Error('拒绝'), { status: 403 })
    }
    return { items: [], total: 0 }
  })
  run('openToggle({id: 7, enabled: true})')
  await run('toggleRole()')
  await run('toggleRole()')
  assert.equal(writes, 1)
  assert.equal(run('toggling.value.id'), 7)
  run("q.value = 'draft'; enabled.value = 'false'; resetFilters()")
  assert.equal(run('q.value'), '')
  assert.equal(run('enabled.value'), '')
})
