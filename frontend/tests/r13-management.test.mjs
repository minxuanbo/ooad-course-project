import test from 'node:test'
import assert from 'node:assert/strict'
import { editor } from './management.fixture.mjs'

test('TC-R13 空选保存需明确二次确认，候选翻页不代替已选集合', async () => {
  let writes = 0
  const page = editor(async (path, method, body) => {
    if (method === 'PUT') {
      assert.equal(body.ids.length, 0)
      writes++
      return {}
    }
    if (path === '/roles/1/permissions') return { ids: [] }
    if (path === '/systems') return [{ id: 1, name: 'RBAC' }]
    return []
  })
  await page.run('loadInitial()')
  await page.run('save()')
  assert.equal(writes, 0)
  assert.equal(page.run('confirmEmpty.value'), true)
  await page.run('save()')
  assert.equal(writes, 1)
})

test('TC-R13 非空整体替换也必须确认对共享角色的影响', async () => {
  let writes = 0
  const page = editor(async (path, method) => {
    if (method === 'PUT') {
      writes++
      return {}
    }
    if (path === '/roles/1/permissions') return { ids: [7] }
    if (path === '/systems') return [{ id: 1, name: 'RBAC' }]
    return []
  })
  await page.run('loadInitial()')
  await page.run('save()')
  assert.equal(writes, 0, '非空配置不能跳过确认直接修改全部持有者')
  await page.run('save()')
  assert.equal(writes, 1)
})
