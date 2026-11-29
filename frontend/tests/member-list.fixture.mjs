import vm from 'node:vm'
import { readFileSync } from 'node:fs'
import { RequestGeneration, errorText } from '../src/lib/presentation.js'

/** 执行真实成员组件脚本，通过可控响应验证筛选与关闭后的数据隔离。 */
function members(props, api) {
  let unmount
  const session = { token: 'session-one', me: { user: { departmentId: 10 } } }
  const context = vm.createContext({
    ref: value => ({ value }), defineProps: () => props, defineEmits: () => () => {},
    onMounted() {}, onUnmounted: fn => { unmount = fn },
    session, api, URLSearchParams, RequestGeneration, errorText,
  })
  const source = readFileSync(new URL('../src/components/MemberList.vue', import.meta.url), 'utf8')
    .match(/<script setup>([\s\S]*?)<\/script>/)[1].replace(/^import .*$/gm, '')
  vm.runInContext(source, context)
  return { run: code => vm.runInContext(code, context), session, close: () => unmount() }
}

export { members }
