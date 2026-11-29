import test from 'node:test'
import assert from 'node:assert/strict'
import { members } from './member-list.fixture.mjs'

test('TC-R30 关闭、筛选切换及身份变化不能让晚响应回填成员', async () => {
  for (const action of ['close', 'identity', 'query']) {
    const finishes = []
    const view = members({ department: { id: 10 } }, () => new Promise(resolve => finishes.push(resolve)))
    const pending = view.run('load()')
    let next
    if (action === 'close') view.close()
    if (action === 'identity') view.session.token = 'session-two'
    if (action === 'query') next = view.run("scope.value='SUBTREE'; load()")
    finishes[0]({ items: [{ id: 999 }], total: 1 })
    await pending
    assert.equal(view.run('rows.value.length'), 0, action)
    if (next) {
      finishes[1]({ items: [{ id: 2 }], total: 1 })
      await next
      assert.equal(view.run('rows.value[0].id'), 2)
    }
  }
})
