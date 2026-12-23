import test from 'node:test'
import assert from 'node:assert/strict'
import { workspace, departments } from './department-workspace.fixture.mjs'

test('TC-R11 有效级别、全局资格或写权限变化后，旧部门操作标记不能回填', async () => {
  const writeRoutes = ['POST /departments', 'PATCH /departments/{id}', 'DELETE /departments/{id}']
  for (const changed of [...writeRoutes, 'managementLevel', 'globalScope']) {
    const grants = new Set(['GET /departments', ...writeRoutes])
    let finish
    const page = workspace(
      () => new Promise((resolve) => { finish = resolve }),
      (method, path) => grants.has(`${method} ${path}`),
    )
    const pending = page.run('load()')
    if (writeRoutes.includes(changed)) grants.delete(changed)
    else page.session.me.user[changed] = changed === 'globalScope' ? false : 3
    finish(structuredClone(departments))
    await pending
    assert.equal(page.run('nodes.value.length'), 0, changed)
  }
})
