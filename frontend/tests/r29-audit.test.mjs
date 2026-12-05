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
