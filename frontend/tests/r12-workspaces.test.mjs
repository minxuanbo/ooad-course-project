import test from 'node:test'
import assert from 'node:assert/strict'
import { workspace } from './workspaces.fixture.mjs'

test('TC-R12 同一人员页翻页筛选复用部门树，范围变化和手动刷新重新读取', async () => {
  const calls = []
  const page = workspace('Users', async (path) => {
    calls.push(path)
    return path === '/departments/tree'
      ? [{ id: 10, parentId: null, name: '本部门' }]
      : { items: [], total: 0 }
  })
  await page.run('load(0)')
  await page.run("filters.value.q='员工';load(1)")
  assert.equal(calls.filter((path) => path === '/departments/tree').length, 1)
  assert.match(calls.at(-1), /page=1/)
  page.session.me.user.departmentId = 20
  await page.run('load(0)')
  assert.equal(calls.filter((path) => path === '/departments/tree').length, 2)
  await page.run('refreshDepartments()')
  assert.equal(calls.filter((path) => path === '/departments/tree').length, 3)
})
