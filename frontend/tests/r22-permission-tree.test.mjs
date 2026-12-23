import assert from 'node:assert/strict'
import test from 'node:test'
import {
  directorySystemCode,
  flattenPermissions,
  isLoginPermission,
  permissionKind,
  permissionDirectory,
  menuReadParents,
  permissionRows,
  visiblePermissionRows,
} from '../src/lib/permission-tree.ts'

test('TC-R22 仅已登记的登录权限置顶，目录父级与业务类型各自保留', () => {
  const nodes = flattenPermissions([
    { id: 1, code: 'LOGIN', type: 'BUTTON', login: false },
    { id: 2, code: 'DOC_MENU', type: 'MENU', children: [{ id: 3, code: 'DOC_READ', type: 'API' }] },
    { id: 4, code: 'ENTER_DOC', type: 'BUTTON', login: true },
  ])
  const rows = permissionRows(nodes)

  assert.deepEqual(rows.map(({ node }) => node.id), [4, 1, 2, 3])
  assert.deepEqual(rows.map(({ ancestors }) => ancestors), [[], [], [], [2]])
  assert.deepEqual(nodes.map(node => node.parentId), [null, null, 2, null])
  assert.equal(permissionKind(nodes[0]), '按钮')
  assert.equal(permissionKind(nodes[2]), '接口')
  assert.equal(isLoginPermission({ code: 'rbac.login', login: false }), false)
  assert.equal(isLoginPermission({ code: 'rbac.login' }), true)
  assert.equal(isLoginPermission({ code: 'LOGIN' }), false)
})

test('TC-R22 管理端登录独立置顶，菜单与旧登录根下的菜单都显示为同级', () => {
  const nodes = flattenPermissions([
    { id: 2, code: 'rbac.departments.menu', type: 'MENU' },
    { id: 1, code: 'rbac.login', type: 'MENU', login: true, children: [
      { id: 3, code: 'rbac.departments.menu', type: 'MENU', children: [
        { id: 4, code: 'rbac.departments.create', type: 'BUTTON' },
      ] },
    ] },
  ])
  const rows = permissionRows(nodes)
  assert.deepEqual(rows.map(({ node }) => node.id), [1, 2, 3, 4])
  assert.deepEqual(rows.map(({ ancestors }) => ancestors), [[], [], [], [3]])
  assert.equal(rows[0].hasChildren, false)
  assert.equal(nodes[2].parentId, 1)
  assert.equal(permissionKind({ type: 'BUTTON', systemCode: 'rbac', includedInMenu: true }), '菜单查看项')
  assert.equal(permissionKind({ type: 'BUTTON', code: 'rbac.users.read', systemCode: 'course' }), '按钮')
})

test('TC-R22 搜索展开匹配祖先，清除搜索恢复折叠，草稿错误节点仍可修改', () => {
  const nodes = [
    { id: 1, name: '登录', code: 'ENTER', login: true, parentId: null },
    { id: 2, name: '菜单', code: 'MENU', parentId: null },
    { id: 3, name: '下载', code: 'DOWNLOAD', parentId: 2 },
    { id: 4, name: '未知父级', code: 'ORPHAN', parentId: 9 },
    { id: 5, name: '环首', code: 'CYCLE_A', parentId: 6 },
    { id: 6, name: '环尾', code: 'CYCLE_B', parentId: 5 },
  ]
  const rows = permissionRows(nodes)
  const collapsed = new Set([2])
  const visibleIds = query => visiblePermissionRows(rows, query, collapsed).map(({ node }) => node.id)

  assert.deepEqual(visibleIds(''), [1, 2, 4, 5, 6])
  assert.deepEqual(visibleIds(' download '), [2, 3])
  assert.deepEqual(visibleIds('环尾'), [5, 6])
  assert.deepEqual(visibleIds('无匹配'), [])
  assert.deepEqual(visibleIds(''), [1, 2, 4, 5, 6])
  assert.deepEqual(nodes.map(node => node.parentId), [null, null, 2, 9, 6, 5])
})

test('TC-R22 七个业务菜单按业务顺序展示，外部同码目录不被重命名', () => {
  const codes = ['rbac.logs.menu', 'rbac.roles.menu', 'rbac.resources.menu', 'rbac.systems.menu',
    'rbac.workspace', 'rbac.departments.menu', 'rbac.roles.constraints.menu']
  const input = codes.map((code, id) => ({ id, code, type: 'MENU', name: '原名', enabled: true }))
  const menu = permissionDirectory(input, 'rbac')
  assert.deepEqual(menu.map(item => item.name), [
    '部门管理菜单', '人员管理菜单', '角色与权限菜单', '授权约束菜单', '资源与API菜单', '应用管理菜单', '鉴权日志菜单',
  ])
  assert.deepEqual(permissionDirectory(input, 'course').map(item => item.name), codes.map(() => '原名'))
  assert.equal(input[0].name, '原名')
})

test('TC-R22 菜单映射失效、父级缺失或外部应用时不吞掉独立读取', () => {
  const menu = { id: 7, systemId: 1, type: 'MENU', enabled: true }
  const read = { id: 8, systemId: 1, parentId: 7, type: 'BUTTON', includedInMenu: true }
  assert.equal(menuReadParents([menu, read], 'rbac').get(8), menu)
  assert.equal(menuReadParents([menu, read], 'course').size, 0)
  assert.equal(menuReadParents([menu, { ...read, includedInMenu: false }], 'rbac').size, 0)
  assert.equal(menuReadParents([read], 'rbac').size, 0)
  assert.equal(menuReadParents([{ ...menu, enabled: false }, read], 'rbac').size, 0)
})

test('TC-R22 平铺旧目录的页面读取显示菜单，辅助读取保留原始编号且不冒充页面', () => {
  const input = ['rbac.departments.tree.read', 'rbac.users.read',
    'rbac.departments.read'].map((code, id) => ({ id, code, type: 'BUTTON', enabled: true, name: code }))
  const flat = permissionDirectory(input, 'rbac')
  assert.deepEqual(flat.map(item => item.id), [2, 1, 0])
  assert.deepEqual(flat.map(item => item.name), ['部门管理菜单', '人员管理菜单', 'rbac.departments.tree.read'])
  assert.equal(permissionKind(flat[0]), '菜单')
  assert.equal(permissionKind({ ...flat[2], systemCode: 'rbac' }), '独立查看项')
  assert.equal(permissionKind({ ...flat[2], systemCode: 'course' }), '按钮')
  assert.equal(flat[0].type, 'BUTTON')
  assert.equal(flat[0].code, 'rbac.departments.read')
  assert.equal(menuReadParents(flat, 'rbac').size, 0)
  assert.deepEqual(visiblePermissionRows(permissionRows(flat), 'rbac.users.read', new Set()).map(row => row.node.id), [1])
})

test('TC-R22 无系统参数默认管理端，未知系统不套用管理端目录', () => {
  const systems = [{ id: 2, code: 'course' }]
  assert.equal(directorySystemCode('', systems), 'rbac')
  assert.equal(directorySystemCode(2, systems), 'course')
  assert.equal(directorySystemCode('2', systems), 'course')
  assert.equal(directorySystemCode(3, systems), '')
})

test('TC-R22 旧课程目录的登录资格与业务菜单平级，保留业务层级和原始关系', () => {
  const nodes = flattenPermissions([
    { id: 1, code: 'LOGIN', type: 'MENU', login: true, children: [
      { id: 2, code: 'MCO', name: '课程管理菜单', type: 'MENU', children: [
        { id: 3, code: 'MCOR', name: '审核课程', type: 'BUTTON' },
      ] },
      { id: 4, code: 'MTR', name: '学期管理菜单', type: 'MENU' },
    ] },
  ])
  const rows = permissionRows(nodes)
  assert.equal(rows[0].hasChildren, false)
  assert.deepEqual(rows.map(row => row.ancestors), [[], [], [2], []])
  assert.deepEqual(nodes.map(node => node.parentId), [null, 1, 2, 1])
})

test('TC-R22 平铺目录按业务菜单展开，不覆盖已保存父级或推断外部应用层级', () => {
  const item = (id, code, parentId = null) => ({ id, code, name: code, type: 'BUTTON', parentId, systemId: 1 })
  const input = [
    item(1, 'rbac.login'), item(2, 'rbac.departments.read'), item(3, 'rbac.departments.create'),
    item(4, 'rbac.users.read'), item(5, 'rbac.departments.tree.read'), item(6, 'rbac.users.create'),
    item(7, 'rbac.roles.read'), item(8, 'rbac.roles.hierarchy.write'), item(9, 'rbac.resources.read'),
    item(10, 'rbac.apis.write'), item(11, 'rbac.systems.page.read'), item(12, 'rbac.systems.create'),
    item(13, 'rbac.logs.read'), item(14, 'rbac.logs.detail.read'),
    item(15, 'rbac.roles.constraints.read'), item(19, 'rbac.roles.constraints.write'),
    { ...item(16, 'manual'), type: 'MENU' }, item(17, 'rbac.users.disable', 16), item(18, 'unrelated'),
  ]
  const directory = permissionDirectory(input, 'rbac')
  const rows = permissionRows(directory)
  const ancestors = id => rows.find(row => row.node.id === id).ancestors
  for (const [id, parent] of [[3, 2], [5, 4], [6, 4], [8, 7], [10, 9], [12, 11], [14, 13], [17, 16], [19, 15]]) {
    assert.deepEqual(ancestors(id), [parent])
  }
  assert.deepEqual(ancestors(18), [])
  assert.deepEqual(rows.filter(row => row.hasChildren).map(row => row.node.id), [2, 4, 7, 15, 9, 11, 13, 16])
  assert.equal(directory.find(node => node.id === 3).parentId, null)
  assert.equal(permissionRows(permissionDirectory(input, 'course')).filter(row => row.hasChildren).length, 1)
  assert.equal(menuReadParents(directory, 'rbac').size, 0)
})
