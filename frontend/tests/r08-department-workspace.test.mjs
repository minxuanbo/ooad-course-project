import test from 'node:test'
import assert from 'node:assert/strict'
import { workspace, departments, navigation } from './department-workspace.fixture.mjs'

test('TC-R08 请求失败清除旧节点，403保存保留草稿且阻止再次写入', async () => {
  let fail = false,
    writes = 0
  const page = workspace(async (path, method = 'GET') => {
    if (method === 'PATCH') {
      writes++
      throw Object.assign(Error('范围已变化'), { status: 403 })
    }
    if (fail) throw Error('暂不可用')
    return structuredClone(departments)
  })
  await page.run('load()')
  page.run('rename(nodes.value[1]); name.value = "新名称"')
  await page.run('save()')
  await page.run('save()')
  assert.equal(writes, 1)
  assert.equal(page.run('name.value'), '新名称')
  assert.equal(page.run('actionDenied.value'), true)
  fail = true
  await page.run('load()')
  assert.equal(page.run('nodes.value.length'), 0)
  assert.equal(page.run('selected.value'), null)
  assert.match(page.run('error.value'), /暂不可用/)
})

test('TC-R08 导航按原型分组，撤权后同时移除入口和空分组，根范围限制继续生效', () => {
  const groups = navigation(
    ['/departments', '/users', '/roles', '/systems', '/authorization-logs'],
    true,
  )
  assert.deepEqual(
    [...groups.map((group) => group.label)],
    ['个人工作区', '组织管理', '权限管理', '安全审计'],
  )
  assert.ok(groups.flatMap((group) => group.items).every((item) => item.icon))
  const restricted = navigation(['/departments', '/roles', '/authorization-logs'], false)
  assert.deepEqual([...restricted.map((group) => group.label)], ['个人工作区', '组织管理', '权限管理'])
  assert.deepEqual(
    [...restricted.flatMap((group) => group.items).map((item) => item.path)],
    ['/', '/departments', '/roles'],
  )
  assert.deepEqual([...navigation([], false).map((group) => group.label)], ['个人工作区'])
})
