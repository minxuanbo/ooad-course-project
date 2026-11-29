import test from 'node:test'
import assert from 'node:assert/strict'
import { editor } from './management.fixture.mjs'

test('TC-R30 初始集合读取失败阻止候选查询及覆盖保存，完整重试恢复全部选择', async () => {
  let failed = true,
    writes = 0,
    candidates = 0
  const page = editor(async (path, method) => {
    if (method === 'PUT') {
      writes++
      return {}
    }
    if (path === '/roles/1/permissions') {
      if (failed) throw Object.assign(Error('读取失败'), { status: 500 })
      return { ids: [7, 9] }
    }
    if (path === '/systems') return [{ id: 1, name: 'RBAC' }]
    candidates++
    return [{ id: 7, name: '人员', enabled: true, children: [] }]
  })
  await page.run('loadInitial()')
  assert.equal(page.run('ready.value'), false)
  await page.run('loadCandidates()')
  await page.run('save()')
  assert.equal(candidates, 0)
  assert.equal(writes, 0)
  failed = false
  await page.run('loadInitial()')
  assert.equal(page.run('ready.value'), true)
  assert.deepEqual([...page.run('selected.value')], [7, 9])
  await page.run('loadCandidates()')
  assert.deepEqual([...page.run('selected.value')], [7, 9])
})

test('TC-R30 系统目录候选读取失败后可完整重试，保留初始ID', async () => {
  let systemReads = 0
  const page = editor(async (path) => {
    if (path === '/roles/1/permissions') return { ids: [7, 9] }
    if (path === '/systems') {
      if (++systemReads === 1) throw Error('网络断开')
      return [{ id: 1, name: 'RBAC' }]
    }
    if (path.includes('systemId=')) {
      if (!new URLSearchParams(path.split('?')[1]).get('systemId')) throw Error('缺少系统')
      return []
    }
    throw Error(path)
  })
  await page.run('loadInitial()')
  await page.run('loadCandidates()')
  assert.equal(systemReads, 2)
  assert.equal(page.run('candidateError.value'), '')
  assert.deepEqual([...page.run('selected.value')], [7, 9])
})

test('TC-R30 已关闭弹窗忽略初读晚响应', async () => {
  let complete
  const page = editor(
    () =>
      new Promise((resolve) => {
        complete = resolve
      }),
  )
  const pending = page.run('loadInitial()')
  page.unmount()
  complete({ ids: [99] })
  await pending
  assert.equal(page.run('ready.value'), false)
  assert.equal(page.run('selected.value.size'), 0)
})

test('TC-R30 保存403后保留草稿但禁重复提交失效操作', async () => {
  let writes = 0
  const page = editor(async (path, method) => {
    if (method === 'PUT') {
      writes++
      throw Object.assign(Error('权限已撤销'), { status: 403 })
    }
    if (path === '/roles/1/permissions') return { ids: [7] }
    if (path === '/systems') return [{ id: 1, name: 'RBAC' }]
    return []
  })
  await page.run('loadInitial()')
  await page.run('save()')
  await page.run('save()')
  assert.equal(writes, 1)
  await page.run('save()')
  assert.equal(writes, 1)
  assert.deepEqual([...page.run('selected.value')], [7])
})
