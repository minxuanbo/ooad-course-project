import { queryPath } from '../src/lib/http-query.ts'
import { errorStatus, errorField, errorMessage } from '../src/lib/http-error.ts'
import { loadScript } from './helpers/script.mjs'
import vm from 'node:vm'
import { RequestGeneration, errorText } from '../src/lib/presentation.ts'

/** 执行真实成员组件脚本，通过可控响应验证筛选与关闭后的数据隔离。 */
function members(props, api) {
  let unmount
  const session = { token: 'session-one', me: { user: { departmentId: 10 } } }
  const context = vm.createContext({
    queryPath,
    errorStatus, errorField, errorMessage,
    ref: value => ({ value }), defineProps: () => props, defineEmits: () => () => {},
    onMounted() {}, onUnmounted: fn => { unmount = fn },
    session, api, URLSearchParams, RequestGeneration, errorText,
  })
  const source = loadScript(new URL('../src/components/MemberList.vue', import.meta.url))
  vm.runInContext(source, context)
  return { run: code => vm.runInContext(code, context), session, close: () => unmount() }
}

export { members }
