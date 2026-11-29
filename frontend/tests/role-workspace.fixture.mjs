import vm from 'node:vm'
import { readFileSync } from 'node:fs'
import { RequestGeneration, errorText, organizationRows } from '../src/lib/presentation.js'

/** 运行真实角色页，独立启停只修改状态且继续经过确认、拒绝和刷新处理。 */
function workspace(api) {
  const context = vm.createContext({
    ref: (value) => ({ value }),
    session: { me: { user: { globalScope: true, managementLevel: 5 } } },
    organizationRows,
    onMounted() {},
    onUnmounted() {},
    api,
    canRoute: () => true,
    notify() {},
    refreshSession: async () => {},
    RequestGeneration,
    errorText,
    organizationRows,
    session: { me: { user: { globalScope: true, managementLevel: 5 } } },
    URLSearchParams,
  })
  vm.runInContext(
    readFileSync(new URL('../src/pages/Roles.vue', import.meta.url), 'utf8')
      .match(/<script setup>([\s\S]*?)<\/script>/)[1]
      .replace(/^import .*$/gm, ''),
    context,
  )
  return (code) => vm.runInContext(code, context)
}

export { workspace }
