import test from 'node:test'
import assert from 'node:assert/strict'
import { workspace, departments } from './department-workspace.fixture.mjs'

test('TC-R10 维护仅用服务端可执行标记，删除选中空部门后回到父部门', async () => {
  const calls = []
  let data = structuredClone(departments)
  const page = workspace(async (path, method = 'GET', body) => {
    calls.push({ path, method, body })
    if (method === 'DELETE') {
      data = data.filter((node) => node.id !== 13)
      return null
    }
    return structuredClone(data)
  })
  await page.run('load()')
  page.run('rename(nodes.value[0]); openDelete(nodes.value[0]); create(nodes.value[2])')
  assert.equal(page.run('editing.value'), null)
  assert.equal(page.run('deleting.value'), null)
  page.run('selectDepartment(nodes.value.find(node => node.id === 13)); openDelete(selected.value)')
  await page.run('remove(deleting.value)')
  assert.equal(page.run('selected.value.id'), 10)
  assert.deepEqual(
    calls.map((call) => [call.path, call.method]),
    [
      ['/departments', 'GET'],
      ['/departments/13', 'DELETE'],
      ['/departments', 'GET'],
    ],
  )
})
