import { queryPath } from '../src/lib/http-query.ts'
import { errorStatus } from '../src/lib/http-error.ts'
import { loadScript } from './helpers/script.mjs'
import vm from 'node:vm'
import { RequestGeneration, errorText } from '../src/lib/presentation.ts'

/** 执行共享角色页脚本，分别提供全局入口和指定目标部门的入口。 */
function workspace(api, department = undefined) {
  const context = vm.createContext({
    queryPath,
    errorStatus,
    ref: (value) => ({ value }),
    defineProps: () => ({ department }),
    defineEmits: () => {},
    onMounted() {},
    onUnmounted() {},
    watch() {},
    api,
    canRoute: () => true,
    notify() {},
    refreshSession: async () => {},
    RequestGeneration,
    errorText,
    session: { me: { user: { globalScope: true, managementLevel: 5 } } },
    URLSearchParams,
  })
  vm.runInContext(
    loadScript(new URL('../src/components/RoleWorkspace.vue', import.meta.url)),
    context,
  )
  return (code) => vm.runInContext(code, context)
}

export { workspace }
