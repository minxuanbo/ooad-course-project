import test from 'node:test'
import assert from 'node:assert/strict'
import { workspace, catalog } from './resource-workspace.fixture.mjs'

test('TC-R19 左侧选择权限只读取该节点完整映射，搜索不覆盖选中详情', async () => {
  const calls = []
  const page = workspace(async (path) => {
    calls.push(path)
    return (
      catalog(path) || {
        ids: [8],
        items: [{ id: 8, method: 'GET', path: '/api/users', enabled: true }],
      }
    )
  })
  await page.run('load()')
  await page.run('selectPermission(nodes.value[1])')
  assert.equal(page.run('selected.value.id'), 2)
  assert.equal(page.run('permissionApis.value[0].path'), '/api/users')
  page.run("q.value = '找不到'")
  assert.equal(page.run('visiblePermissionRows(rows.value, q.value, new Set()).length'), 0)
  assert.equal(page.run('selected.value.id'), 2)
  assert.equal(calls.filter((path) => path === '/systems').length, 1)
})

test('TC-R19 节点映射后发查询胜出，切换系统或卸载后旧映射不回填', async () => {
  for (const action of ['node', 'system', 'unmount']) {
    const finishes = []
    const page = workspace(
      async (path) => catalog(path) || new Promise((resolve) => finishes.push(resolve)),
    )
    const loading = page.run('load()')
    await new Promise((resolve) => setImmediate(resolve))
    let later
    if (action === 'node') later = page.run('selectPermission(nodes.value[1])')
    if (action === 'system') {
      page.run("systemId.value = '9'")
      later = page.run('changeSystem()')
    }
    if (action === 'unmount') page.unmount()
    finishes[0]({ ids: [999], items: [{ id: 999, path: '/old' }] })
    await loading
    assert.ok(!page.run('permissionApis.value?.some(item => item.id === 999)'), action)
    if (later) {
      await new Promise((resolve) => setImmediate(resolve))
      finishes[1]({ ids: [], items: [] })
      await later
    }
  }
})
