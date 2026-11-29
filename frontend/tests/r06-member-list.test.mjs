import test from 'node:test'
import assert from 'node:assert/strict'
import { members } from './member-list.fixture.mjs'

test('TC-R06 部门成员默认直属，含下级切换和状态搜索均提交服务端', async () => {
  const calls = []
  const view = members({ department: { id: 10, name: '部门' } }, async path => {
    calls.push(path)
    return { items: [{ id: 1, departmentId: 10 }], total: 1 }
  })
  await view.run('load()')
  assert.match(calls[0], /departmentId=10/)
  assert.match(calls[0], /departmentScope=DIRECT/)
  await view.run("scope.value='SUBTREE'; q.value=' 员工 '; enabled.value='false'; load(0)")
  const query = new URLSearchParams(calls.at(-1).split('?')[1])
  assert.equal(query.get('departmentScope'), 'SUBTREE')
  assert.equal(query.get('q'), '员工')
  assert.equal(query.get('enabled'), 'false')
})
