import test from 'node:test'
import assert from 'node:assert/strict'
import { organizationRows } from '../src/lib/presentation.ts'

test('TC-R07 部门搜索保留范围内祖先并按子树连续显示，项目人数不重复归属', () => {
  const nodes = [
    { id: 1, parentId: null, name: '总公司' },
    { id: 2, parentId: 1, name: '工程部' },
    { id: 4, parentId: 1, name: '财务部' },
    { id: 3, parentId: 2, name: '第一项目' },
  ]
  assert.deepEqual(
    organizationRows(nodes).map((item) => item.id),
    [1, 2, 3, 4],
  )
  assert.deepEqual(
    organizationRows(nodes, '项目').map((item) => [item.id, item.depth]),
    [
      [1, 0],
      [2, 1],
      [3, 2],
    ],
  )
})
