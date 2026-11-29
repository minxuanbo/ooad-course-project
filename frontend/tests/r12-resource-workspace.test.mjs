import test from 'node:test'
import assert from 'node:assert/strict'
import { workspace, catalog } from './resource-workspace.fixture.mjs'

test('TC-R12 API页保留真实分页与搜索，切换系统清除旧权限及筛选', async () => {
  const paths = []
  const page = workspace(async (path) => {
    paths.push(path)
    return catalog(path) || { items: [], total: 0, ids: [] }
  })
  await page.run('load()')
  await page.run("selectTab('apis')")
  await page.run("q.value = 'POST'; load(1)")
  assert.match(paths.at(-1), /q=POST/)
  assert.match(paths.at(-1), /page=1/)
  await page.run("systemId.value = '9'; changeSystem()")
  assert.equal(page.run('selected.value'), null)
  assert.equal(page.run('permissionApis.value'), null)
  assert.equal(page.run('q.value'), '')
  assert.match(paths.at(-1), /systemId=9/)
})
