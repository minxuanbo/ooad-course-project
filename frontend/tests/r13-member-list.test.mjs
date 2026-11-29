import test from 'node:test'
import assert from 'node:assert/strict'
import { members } from './member-list.fixture.mjs'

test('TC-R13 角色成员按保存关联查询，翻页保留筛选，失败清除旧成员', async () => {
  let fail = false
  const calls = []
  const view = members({ role: { id: 7, name: '已停用角色', enabled: false } }, async path => {
    calls.push(path)
    if (fail) throw Object.assign(Error('拒绝'), { status: 403 })
    return { items: [{ id: 3 }], total: 40 }
  })
  await view.run('load()')
  await view.run('load(1)')
  assert.match(calls.at(-1), /roleId=7/)
  assert.match(calls.at(-1), /page=1/)
  assert(!calls.at(-1).includes('departmentScope'))
  fail = true
  await view.run('load(0)')
  assert.equal(view.run('rows.value.length'), 0)
  assert.equal(view.run('total.value'), 0)
  assert.notEqual(view.run('error.value'), '')
})
