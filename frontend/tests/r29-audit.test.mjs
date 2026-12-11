import { queryPath, queryString } from '../src/lib/http-query.ts'
import { errorText } from '../src/lib/presentation.ts'
import { errorMessage, errorField } from '../src/lib/http-error.ts'
import { loadScript } from './helpers/script.mjs'
import { readFileSync } from 'node:fs'
import vm from 'node:vm'
import test from 'node:test'
import assert from 'node:assert/strict'

test('TC-R29 log pagination binds filters to the first page and resets after unmount', async () => {
  const calls = []
  let unmount
  const context = vm.createContext({
    queryPath, queryString, errorText,
    errorMessage, errorField,
    ref: (value) => ({ value }),
    URLSearchParams,
    onMounted() {},
    onUnmounted: (fn) => {
      unmount = fn
    },
    api: async (path, method, body) => {
      calls.push({ path, method, body })
      return {
        items: [{ id: calls.length }],
        nextCursor: 'cursor-one',
        hasMore: true,
      }
    },
  })
  const source = loadScript(new URL('../src/pages/AuditLogs.vue', import.meta.url))
  vm.runInContext(source, context)
  const run = (s) => vm.runInContext(s, context)
  await run("filters.value.username='first';load()")
  await run('load(true)')
  assert.match(calls[1].path, /username=first/)
  assert.match(calls[1].path, /cursor=cursor-one/)
  assert.equal(run('rows.value.length'), 2)
  await run("filters.value.username='changed';load(true)")
  assert.equal(calls.length, 2, '修改条件后不能续查旧快照')
  unmount()
  await run('load()')
  assert.equal(run('rows.value.length'), 0)
})

test('TC-R29 archive requests and archived filters are removed from the log page', () => {
  const source = readFileSync(new URL('../src/pages/AuditLogs.vue', import.meta.url), 'utf8')
  assert(!source.includes('/authorization-logs/archive'))
  assert(!source.includes('storage'))
})

test('TC-R29 详情按 ID 重新读取，失败显示错误，关闭后忽略迟到响应', async () => {
  const calls = []
  const pending = []
  const source = loadScript(new URL('../src/pages/AuditLogs.vue', import.meta.url))
  const context = vm.createContext({
    ref: (value) => ({ value }), onMounted() {}, onUnmounted() {},
    errorText: (error) => error.message,
    api: (path) => {
      calls.push(path)
      return new Promise((resolve, reject) => pending.push({ resolve, reject }))
    },
  })
  vm.runInContext(source, context)
  const run = (code) => vm.runInContext(code, context)
  const template = readFileSync(new URL('../src/pages/AuditLogs.vue', import.meta.url), 'utf8')
  const handler = template.split("查看详情")[0].split("<button").at(-1).match(/@click="([^"]+)"/)[1]
  const click = handler.replace("detail =", "detail.value =")
  const open = id => run(`{ const row = { id: ${id} }; ${click} }`)
  const first = open(17)
  assert.deepEqual(calls, ['/authorization-logs/17'])
  pending[0].resolve({ id: 17, reason: '从接口读回' })
  await first
  assert.equal(run('detail.value.reason'), '从接口读回')

  const second = open(18)
  pending[1].reject(new Error('审计日志暂不可用'))
  await second
  assert.equal(run('detailError.value'), '审计日志暂不可用')
  assert.equal(run('detail.value'), null)

  const closed = open(19)
  run('closeDetail()')
  pending[2].resolve({ id: 19 })
  await closed
  assert.equal(run('detailId.value'), null)
  assert.equal(run('detail.value'), null)
})
