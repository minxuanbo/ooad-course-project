import test from 'node:test'
import assert from 'node:assert/strict'
import { workspace } from './role-workspace.fixture.mjs'

test('TC-R14 部门角色创建携带所属部门且筛选类型发给服务端', async () => {
  const requests = []
  const run = workspace(async (path, method, body) => {
    requests.push({ path, method, body })
    if (path === '/departments/tree') return [{ id: 1, name: '总公司', parentId: null }, { id: 2, name: '工程部', parentId: 1 }]
    return { items: [], total: 0 }
  })
  await run('edit()')
  run("form.value = { code: ' dept-read ', name: ' 工程查看 ', type: 'DEPARTMENT_CUSTOM', ownerDepartmentId: '2' }")
  await run('save()')
  assert.deepEqual(JSON.parse(JSON.stringify(requests.find(item => item.method === 'POST').body)), {
    code: 'dept-read', name: '工程查看', type: 'DEPARTMENT_CUSTOM', ownerDepartmentId: 2,
  })
  run("roleType.value = 'APPLICATION_PRESET'")
  await run('load()')
  assert.ok(requests.at(-1).path.includes('type=APPLICATION_PRESET'))
})

test('TC-R14 部门角色定义资格与受限读取能力分开，局部领导没有写入口', () => {
  const run = workspace(async () => ({ items: [], total: 0 }))
  run('session.me.user.managementLevel = 4')
  assert.equal(run("canDefine({type: 'DEPARTMENT_CUSTOM'}, 'PATCH', '/roles/{id}')"), false)
  run('session.me.user.managementLevel = 5')
  assert.equal(run("canDefine({type: 'DEPARTMENT_CUSTOM'}, 'PATCH', '/roles/{id}')"), true)
})

test('TC-R14 单独启停前不写入，确认后仅提交状态字段', async () => {
  const writes = []
  const run = workspace(async (path, method, body) => {
    if (method === 'PATCH') writes.push({ path, body })
    return { items: [], total: 0 }
  })
  run("openToggle({id: 7, name: '查询角色', enabled: true})")
  assert.equal(writes.length, 0)
  await run('toggleRole()')
  assert.equal(writes[0].path, '/roles/7')
  assert.deepEqual(JSON.parse(JSON.stringify(writes[0].body)), { enabled: false })
  assert.equal(run('toggling.value'), null)
})
