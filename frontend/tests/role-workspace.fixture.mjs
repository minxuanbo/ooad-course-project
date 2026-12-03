import vm from 'node:vm'
import { readFileSync } from 'node:fs'
import { RequestGeneration, errorText } from '../src/lib/presentation.js'

/** 执行共享角色页脚本，分别提供全局入口和指定目标部门的入口。 */
function workspace(api, department = undefined) {
  const context = vm.createContext({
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
    readFileSync(new URL('../src/components/RoleWorkspace.vue', import.meta.url), 'utf8')
      .match(/<script setup>([\s\S]*?)<\/script>/)[1]
      .replace(/^import .*$/gm, ''),
    context,
  )
  return (code) => vm.runInContext(code, context)
}

export { workspace }
