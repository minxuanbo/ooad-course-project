import test from 'node:test'
import assert from 'node:assert/strict'
import { workspace } from './role-workspace.fixture.mjs'

test('TC-R25 部门读取自身可用角色并只写单条关系', async () => {
  const requests = []
  const run = workspace(async (path, method, body) => {
    requests.push({ path, method, body })
    return { items: [{ id: 17 }], total: 1 }
  }, { id: 2, name: '工程部' })
  await run('load()')
  let query = new URLSearchParams(requests.at(-1).path.split('?')[1])
  assert.equal(query.has('type'), false)
  assert.equal(query.get('availableToDepartmentId'), '2')
  assert.equal(query.get('policyAllowed'), 'true')
  await run('togglePolicyList()')
  await run('configureDepartment({id: 17}, true)')
  const patch = requests.find((item) => item.method === 'PATCH')
  assert.equal(patch.path, '/departments/2')
  assert.deepEqual(JSON.parse(JSON.stringify(patch.body)), { roleId: 17, roleAllowed: true })
  query = new URLSearchParams(requests.at(-1).path.split('?')[1])
  assert.equal(query.get('policyAllowed'), 'false')
  assert.equal(requests.some(({ method }) => method === 'POST'), false)
})

test('TC-R25 角色目录不按角色来源筛选，新建仅提交编码和名称', async () => {
  const requests = []
  const run = workspace(async (path, method, body) => {
    requests.push({ path, method, body })
    return { items: [], total: 0 }
  })
  run('edit()')
  run("form.value.code = ' global-read '; form.value.name = ' 全局查看 '")
  await run('save()')
  const query = new URLSearchParams(requests.at(-1).path.split('?')[1])
  assert.equal(query.has('type'), false)
  assert.equal(query.has('availableToDepartmentId'), false)
  assert.deepEqual(JSON.parse(JSON.stringify(requests.find((item) => item.method === 'POST').body)), {
    code: 'global-read', name: '全局查看',
  })
  assert.equal(requests.some(({ path }) => path.startsWith('/departments')), false)
})

test('TC-R25 新建角色表单不区分自定义角色类型', () => {
  const run = workspace(async () => ({ items: [], total: 0 }))
  run('edit()')
  assert.equal(run("Object.hasOwn(form.value, 'type')"), false)
})

test('TC-R25 部门角色定义资格与读取能力分开，局部领导没有写入口', () => {
  const run = workspace(async () => ({ items: [], total: 0 }), { id: 2, name: '工程部' })
  run('session.me.user.managementLevel = 4')
  assert.equal(run("canDefine({type: 'DEPARTMENT_CUSTOM', ownerDepartmentId: 2}, 'PATCH', '/roles/{id}')"), false)
  run('session.me.user.managementLevel = 5')
  assert.equal(run("canDefine({type: 'DEPARTMENT_CUSTOM', ownerDepartmentId: 2}, 'PATCH', '/roles/{id}')"), true)
})

test('TC-R25 全组织目录维护已有部门角色同样要求可信根和有效五级', () => {
  const run = workspace(async () => ({ items: [], total: 0 }))
  const configuration = "canDefine({type: 'DEPARTMENT_CUSTOM'}, 'PUT', '/roles/{id}/permissions')"
  assert.equal(run(configuration), true)
  run('session.me.user.managementLevel = 4')
  assert.equal(run(configuration), false)
  assert.equal(run("canDefine({type: 'GLOBAL_CUSTOM', departmentAvailabilityConfigured: true}, 'PATCH', '/roles/{id}')"), false)
  assert.equal(run("canDefine({type: 'GLOBAL_CUSTOM', departmentAvailabilityConfigured: false}, 'PATCH', '/roles/{id}')"), true)
  assert.equal(run("canDefine({type: 'APPLICATION_PRESET', departmentAvailabilityConfigured: true}, 'PATCH', '/roles/{id}')"), false)
  run('session.me.user.managementLevel = 5; session.me.user.globalScope = false')
  assert.equal(run(configuration), false)
})

test('TC-R25 有持有者时保留部门角色并回显冲突', async () => {
  const run = workspace(async (_path, method) => {
    if (method === 'PATCH') throw Object.assign(Error('请先撤回该部门员工已持有的此角色'), { status: 409 })
    return { items: [{ id: 17 }], total: 1 }
  }, { id: 2, name: '工程部' })
  await run('load()')
  await run('configureDepartment({id: 17}, false)')
  assert.match(run('policyError.value.message'), /请先撤回/)
  assert.equal(run('policyError.value.status'), 409)
  assert.equal(run('rows.value[0].id'), 17)
  assert.equal(run('saving.value'), false)
})

test('TC-R25 同一个部门的在途配置不会重复发送', async () => {
  const writes = []
  let finish
  const run = workspace(async (_path, method, body) => {
    if (method !== 'PATCH') return { items: [], total: 0 }
    writes.push(body)
    return new Promise((resolve) => { finish = resolve })
  }, { id: 2, name: '工程部' })
  const pending = run('configureDepartment({id: 17}, true)')
  await run('configureDepartment({id: 17}, true)')
  assert.equal(writes.length, 1)
  finish()
  await pending
  assert.equal(run('saving.value'), false)
})

test('TC-R25 单独启停前不写入，确认后仅提交状态字段', async () => {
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
