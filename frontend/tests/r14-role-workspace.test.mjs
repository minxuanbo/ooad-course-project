import test from 'node:test'
import assert from 'node:assert/strict'
import { workspace } from './role-workspace.fixture.mjs'

test('TC-R14 部门角色创建及查询固定为当前部门节点', async () => {
  const requests = []
  const run = workspace(async (path, method, body) => {
    requests.push({ path, method, body })
    return { items: [], total: 0 }
  }, { id: 2, name: '工程部' })
  await run('edit()')
  run("form.value = { code: ' dept-read ', name: ' 工程查看 ' }")
  await run('save()')
  assert.deepEqual(JSON.parse(JSON.stringify(requests.find(item => item.method === 'POST').body)), {
    code: 'dept-read', name: '工程查看', type: 'DEPARTMENT_CUSTOM', ownerDepartmentId: 2,
  })
  run("roleType.value = 'APPLICATION_PRESET'")
  await run('load()')
  const query = new URLSearchParams(requests.at(-1).path.split('?')[1])
  assert.equal(query.get('type'), 'DEPARTMENT_CUSTOM')
  assert.equal(query.get('ownerDepartmentId'), '2')
})

test('TC-R14 全组织角色目录可筛选全部类型，默认新建全局自定义角色', async () => {
  const requests = []
  const run = workspace(async (path, method, body) => {
    requests.push({ path, method, body })
    return { items: [], total: 0 }
  })
  run("roleType.value = 'APPLICATION_PRESET'")
  await run('edit()')
  run("form.value = { code: 'global-read', name: '全局查看' }")
  await run('save()')
  const query = new URLSearchParams(requests.at(-1).path.split('?')[1])
  assert.equal(query.get('type'), 'APPLICATION_PRESET')
  assert.equal(query.has('ownerDepartmentId'), false)
  assert.deepEqual(JSON.parse(JSON.stringify(requests.find((item) => item.method === 'POST').body)), {
    code: 'global-read', name: '全局查看', type: 'GLOBAL_CUSTOM',
  })
})

test('TC-R14 部门角色定义资格与读取能力分开，局部领导没有写入口', () => {
  const run = workspace(async () => ({ items: [], total: 0 }), { id: 2, name: '工程部' })
  run('session.me.user.managementLevel = 4')
  assert.equal(run("canDefine({type: 'DEPARTMENT_CUSTOM', ownerDepartmentId: 2}, 'PATCH', '/roles/{id}')"), false)
  run('session.me.user.managementLevel = 5')
  assert.equal(run("canDefine({type: 'DEPARTMENT_CUSTOM', ownerDepartmentId: 2}, 'PATCH', '/roles/{id}')"), true)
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
