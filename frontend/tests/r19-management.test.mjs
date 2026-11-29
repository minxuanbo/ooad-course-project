import test from 'node:test'
import assert from 'node:assert/strict'
import { editor } from './management.fixture.mjs'

test('TC-R19 跨应用映射候选从目标权限所属系统开始，已选集合保留', async () => {
  const paths = []
  const page = editor(
    async (path) => {
      paths.push(path)
      if (path === '/permissions/7/apis')
        return { ids: [70], items: [{ id: 70, method: 'GET', path: '/courses' }] }
      if (path === '/systems')
        return [
          { id: 1, name: 'RBAC' },
          { id: 9, name: '课程' },
        ]
      return { items: [], total: 0 }
    },
    { kind: 'apis', readPath: '/permissions/7/apis', savePath: '/permissions/7/apis', systemId: 9 },
  )
  await page.run('loadInitial()')
  assert.ok(paths.some((path) => path.startsWith('/api-resources?') && path.includes('systemId=9')))
  assert.deepEqual([...page.run('selected.value')], [70])
})
