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
  run("form.value.code = 'global-read'; form.value.name = '全局查看'")
  await run('save()')
  const query = new URLSearchParams(requests.at(-1).path.split('?')[1])
  assert.equal(query.get('type'), 'APPLICATION_PRESET')
  assert.equal(query.has('ownerDepartmentId'), false)
  assert.deepEqual(JSON.parse(JSON.stringify(requests.find((item) => item.method === 'POST').body)), {
    code: 'global-read', name: '全局查看', type: 'GLOBAL_CUSTOM',
  })
})

test('TC-R14 全局新建部门角色要求有效所属部门，保存只发送明确归属', async () => {
  const writes = []
  const run = workspace(async (path, method, body) => {
    if (method === 'POST') writes.push(body)
    if (path === '/departments/tree') return [
      { id: 1, parentId: null, name: '总公司' },
      { id: 2, parentId: 1, name: '工程部' },
    ]
    return { items: [], total: 0 }
  })
  await run('edit()')
  run("form.value.code = 'dept-new'; form.value.name = '新建部门角色'")
  await run("selectCreateType('DEPARTMENT_CUSTOM')")
  await run('save()')
  assert.deepEqual(writes, [])
  run('form.value.ownerDepartmentId = 2')
  await run('save()')
  assert.deepEqual(JSON.parse(JSON.stringify(writes)), [{
    code: 'dept-new', name: '新建部门角色', type: 'DEPARTMENT_CUSTOM', ownerDepartmentId: 2,
  }])
})

test('TC-R14 部门角色定义资格与读取能力分开，局部领导没有写入口', () => {
  const run = workspace(async () => ({ items: [], total: 0 }), { id: 2, name: '工程部' })
  run('session.me.user.managementLevel = 4')
  assert.equal(run("canDefine({type: 'DEPARTMENT_CUSTOM', ownerDepartmentId: 2}, 'PATCH', '/roles/{id}')"), false)
  run('session.me.user.managementLevel = 5')
  assert.equal(run("canDefine({type: 'DEPARTMENT_CUSTOM', ownerDepartmentId: 2}, 'PATCH', '/roles/{id}')"), true)
})

test('TC-R14 全组织目录维护已有部门角色同样要求可信根和有效五级', () => {
  const run = workspace(async () => ({ items: [], total: 0 }))
  const configuration = "canDefine({type: 'DEPARTMENT_CUSTOM'}, 'PUT', '/roles/{id}/permissions')"
  assert.equal(run(configuration), true)
  run('session.me.user.managementLevel = 4')
  assert.equal(run(configuration), false)
  run('session.me.user.managementLevel = 5; session.me.user.globalScope = false')
  assert.equal(run(configuration), false)
})

test('TC-R14 部门目录读取失败后可重试，名称与编码始终保留', async () => {
  let reads = 0
  const run = workspace(async (path) => {
    if (path === '/departments/tree') {
      if (++reads === 1) throw Error('部门目录读取失败')
      return [{ id: 1, parentId: null, name: '总公司' }]
    }
    return { items: [], total: 0 }
  })
  run('edit()')
  run("form.value.code = 'dept-retry'; form.value.name = '归属查询重试'")
  await run("selectCreateType('DEPARTMENT_CUSTOM')")
  assert.match(run('ownerDirectoryError.value'), /部门目录读取失败/)
  assert.equal(run('canSaveCreation()'), false)
  await run('loadOwnerDepartments()')
  assert.equal(run('ownerDirectoryError.value'), '')
  assert.equal(run('currentOwnerDirectory().items[0].id'), 1)
  assert.equal(run('form.value.code'), 'dept-retry')
  assert.equal(run('form.value.name'), '归属查询重试')
})

test('TC-R14 所属部门在提交前删除时刷新目录并允许重新选择', async () => {
  let reads = 0
  const writes = []
  const run = workspace(async (path, method, body) => {
    if (method === 'POST') {
      writes.push(body)
      if (body.ownerDepartmentId === 2) throw Object.assign(Error('所属部门不存在'), { status: 404 })
    }
    if (path === '/departments/tree') {
      return ++reads === 1
        ? [{ id: 2, parentId: null, name: '已删除部门' }]
        : [{ id: 4, parentId: null, name: '现存部门' }]
    }
    return { items: [], total: 0 }
  })
  run('edit()')
  run("form.value.code = 'dept-move'; form.value.name = '重新选部门'")
  await run("selectCreateType('DEPARTMENT_CUSTOM')")
  run('form.value.ownerDepartmentId = 2')
  await run('save()')
  assert.match(run('actionError.value'), /所属部门不存在/)
  assert.equal(run('form.value.ownerDepartmentId'), '')
  assert.equal(run('form.value.name'), '重新选部门')
  assert.equal(run('currentOwnerDirectory().items[0].id'), 4)
  assert.equal(run('canSaveCreation()'), false)
  run('form.value.ownerDepartmentId = 4')
  await run('save()')
  assert.deepEqual(writes.map((body) => body.ownerDepartmentId), [2, 4])
  assert.equal(run('editing.value'), null)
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
