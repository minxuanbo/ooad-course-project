import test from 'node:test'
import assert from 'node:assert/strict'
import { workspace, roots, catalog } from './resource-workspace.fixture.mjs'

test('TC-R30 映射读取失败不显示为零映射，无读取能力时不请求或沿用旧详情', async () => {
  let failure = true
  const page = workspace(async (path) => {
    if (catalog(path)) return catalog(path)
    if (failure) throw Error('映射暂不可用')
    return { ids: [], items: [] }
  })
  await page.run('load()')
  assert.equal(page.run('permissionApis.value'), null)
  assert.match(page.run('mappingError.value'), /暂不可用/)
  failure = false
  await page.run('loadPermissionApis()')
  assert.equal(page.run('permissionApis.value.length'), 0)
  const paths = []
  const restricted = workspace(
    async (path) => {
      paths.push(path)
      return catalog(path)
    },
    (method, path) => path !== '/permissions/{id}/apis',
  )
  await restricted.run('load()')
  assert.equal(paths.filter((path) => /\/permissions\/\d+\/apis/.test(path)).length, 0)
  assert.equal(restricted.run('permissionApis.value'), null)
})

test('TC-R30 只有权限树或API读取能力时使用服务端默认系统，不请求未授权目录', async () => {
  for (const tab of ['permissions', 'apis']) {
    const paths = []
    const capability = tab === 'permissions' ? '/permissions/tree' : '/api-resources'
    const page = workspace(
      async (path) => {
        paths.push(path)
        return path.startsWith('/permissions/tree')
          ? structuredClone(roots)
          : { items: [], total: 0 }
      },
      (method, path) => path === capability,
    )
    await page.run(`tab.value = '${tab}'; load()`)
    assert.ok(paths.every((path) => !path.startsWith('/systems')))
    assert.equal(new URLSearchParams(paths[0].split('?')[1]).has('systemId'), false)
    assert.equal(page.run('error.value'), '')
  }
})
