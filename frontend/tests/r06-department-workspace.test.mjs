import test from 'node:test'
import assert from 'node:assert/strict'
import { workspace, departments } from './department-workspace.fixture.mjs'

test('TC-R06 部门树选择后只显示直属下级，搜索保留祖先且不改变当前部门', async () => {
  const calls = []
  const page = workspace(async (path) => {
    calls.push(path)
    return structuredClone(departments)
  })
  await page.run('load()')
  assert.equal(page.run('selected.value.id'), 10)
  assert.deepEqual([...page.run('directChildren.value.map(node => node.id)')], [11, 13])
  page.run('selectDepartment(nodes.value.find(node => node.id === 11))')
  assert.deepEqual([...page.run('directChildren.value.map(node => node.id)')], [12])
  page.run("q.value = '滨江'")
  assert.deepEqual([...page.run('treeRows.value.map(node => node.id)')], [10, 11, 12])
  assert.equal(page.run('selected.value.id'), 11)
  assert.deepEqual([...page.run('breadcrumbs.value.map(node => node.id)')], [10, 11])
  assert.deepEqual(calls, ['/departments'], '切换节点和搜索不附带后端请求')
})

test('TC-R06 折叠隐藏整棵后代，搜索暂时展开路径，清空后保留折叠选择', async () => {
  const page = workspace(async () => structuredClone(departments))
  await page.run('load()')
  page.run('toggleDepartment(10)')
  assert.deepEqual([...page.run('treeRows.value.map(node => node.id)')], [10])
  page.run("q.value = '滨江'")
  assert.deepEqual([...page.run('treeRows.value.map(node => node.id)')], [10, 11, 12])
  page.run("q.value = ''")
  assert.deepEqual([...page.run('treeRows.value.map(node => node.id)')], [10])
  page.run('selectDepartment(nodes.value.find(node => node.id === 12))')
  assert.ok(page.run('treeRows.value.some(node => node.id === 12)'))
  assert.equal(page.run('directChildren.value.length'), 0)
})

test('TC-R06 旧范围、较旧请求和卸载后的响应不回填部门详情', async () => {
  for (const action of ['scope', 'request', 'unmount']) {
    const finish = []
    const page = workspace(() => new Promise((resolve) => finish.push(resolve)))
    const pending = page.run('load()')
    let later
    if (action === 'scope') page.session.me.user.departmentId = 99
    if (action === 'request') later = page.run('load()')
    if (action === 'unmount') page.unmount()
    finish[0](structuredClone(departments))
    await pending
    assert.equal(page.run('nodes.value.length'), 0, action)
    if (later) {
      finish[1]([])
      await later
    }
    assert.equal(page.run('selected.value'), null, action)
  }
})
