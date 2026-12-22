import test from 'node:test'
import assert from 'node:assert/strict'
import { workspace } from './workspaces.fixture.mjs'

test('TC-R08 工作台读取失败可重试，审计不可用时保留应用入口', async () => {
  let failed = true
  const page = workspace('Home', async () => {
    if (failed) throw Error('工作台暂不可用')
    return { applications: [{ code: 'rbac' }], historyAvailable: false, recent: [] }
  })
  await page.run('load()')
  assert.notEqual(page.run('error.value'), '')
  failed = false
  await page.run('load()')
  assert.equal(page.run('result.value.applications[0].code'), 'rbac')
  assert.equal(page.run('error.value'), '')
})

test('TC-R08 卸载工作台后丢弃晚到的响应', async () => {
  let finish
  const page = workspace('Home', () => new Promise(resolve => { finish = resolve }))
  const pending = page.run('load()')
  page.unmount()
  finish({ applications: [{ code: 'rbac' }] })
  await pending
  assert.equal(page.run('result.value'), null)
})

test('TC-R08 部门树读取失败不当作空树缓存，下一次查询完整重试', async () => {
  let treeReads = 0,
    userReads = 0
  const page = workspace('Users', async (path) => {
    if (path === '/departments/tree') {
      if (++treeReads === 1) throw Error('部门暂不可用')
      return []
    }
    userReads++
    return { items: [], total: 0 }
  })
  await page.run('load()')
  assert.equal(userReads, 0)
  await page.run('load()')
  assert.equal(treeReads, 2)
  assert.equal(userReads, 1)
})

test('TC-R08 人员读取期间范围变化，旧人员与部门选项均不能回填', async () => {
  let finish, started
  const waiting = new Promise((resolve) => {
    started = resolve
  })
  const page = workspace('Users', async (path) => {
    if (path === '/departments/tree') return [{ id: 10, parentId: null, name: '原范围' }]
    started()
    return new Promise((resolve) => {
      finish = resolve
    })
  })
  const pending = page.run('load()')
  await waiting
  page.session.me.user.departmentId = 20
  finish({ items: [{ id: 3, name: '旧范围人员' }], total: 1 })
  await pending
  assert.equal(page.run('rows.value.length'), 0)
  assert.equal(page.run('departments.value.length'), 0)
})

test('TC-R08 请求403刷新到新范围后清除旧树，下次读取新范围', async () => {
  let treeReads = 0,
    failed = true
  const page = workspace('Users', async (path) => {
    if (path === '/departments/tree') {
      treeReads++
      return [{ id: 10, parentId: null, name: '原部门' }]
    }
    if (failed) {
      page.session.me.user.departmentId = 20
      throw Object.assign(Error('范围变化'), { status: 403 })
    }
    return { items: [], total: 0 }
  })
  await page.run('load()')
  assert.equal(page.run('departments.value.length'), 0)
  failed = false
  await page.run('load()')
  assert.equal(treeReads, 2)
})
