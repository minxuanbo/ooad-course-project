import assert from 'node:assert/strict'
import test from 'node:test'
import {
  flattenPermissions,
  isLoginPermission,
  permissionKind,
  permissionRows,
  visiblePermissionRows,
} from '../src/lib/permission-tree.ts'

test('TC-R32 仅已登记的登录权限置顶，目录父级与业务类型各自保留', () => {
  const nodes = flattenPermissions([
    { id: 1, code: 'LOGIN', type: 'BUTTON', login: false },
    { id: 2, code: 'DOC_MENU', type: 'MENU', children: [{ id: 3, code: 'DOC_READ', type: 'API' }] },
    { id: 4, code: 'ENTER_DOC', type: 'BUTTON', login: true },
  ])
  const rows = permissionRows(nodes)

  assert.deepEqual(rows.map(({ node }) => node.id), [4, 1, 2, 3])
  assert.deepEqual(rows.map(({ ancestors }) => ancestors), [[], [4], [4], [4, 2]])
  assert.deepEqual(nodes.map(node => node.parentId), [null, null, 2, null])
  assert.equal(permissionKind(nodes[0]), '按钮')
  assert.equal(permissionKind(nodes[2]), '接口')
  assert.equal(isLoginPermission({ code: 'rbac.login', login: false }), false)
  assert.equal(isLoginPermission({ code: 'rbac.login' }), true)
  assert.equal(isLoginPermission({ code: 'LOGIN' }), false)
})

test('TC-R32 管理端登录独立置顶，菜单与旧登录根下的菜单都显示为同级', () => {
  const nodes = flattenPermissions([
    { id: 2, code: 'rbac.overview.menu', type: 'MENU' },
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
  assert.equal(permissionKind({ type: 'BUTTON', includedInMenu: true }), '接口')
  assert.equal(permissionKind({ type: 'BUTTON', code: 'rbac.users.read', systemCode: 'course' }), '按钮')
})

test('TC-R32 搜索展开匹配祖先，清除搜索恢复折叠，草稿错误节点仍可修改', () => {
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
  assert.deepEqual(visibleIds(' download '), [1, 2, 3])
  assert.deepEqual(visibleIds('环尾'), [1, 5, 6])
  assert.deepEqual(visibleIds('无匹配'), [])
  assert.deepEqual(visibleIds(''), [1, 2, 4, 5, 6])
  assert.deepEqual(nodes.map(node => node.parentId), [null, null, 2, 9, 6, 5])
})
