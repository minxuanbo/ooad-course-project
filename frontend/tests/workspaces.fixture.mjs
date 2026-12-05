import { queryPath } from '../src/lib/http-query.ts'
import { errorStatus } from '../src/lib/http-error.ts'
import { loadScript } from './helpers/script.mjs'
import vm from 'node:vm'
import { RequestGeneration, errorText, organizationRows } from '../src/lib/presentation.ts'
import { canOpenWorkspace, workspaceNavigation } from '../src/lib/workspaces.ts'

/** 执行真实页面脚本，使用可控HTTP响应核对状态，不复制页面加载算法。 */
function workspace(name, api) {
  let unmount
  const session = {
    token: 'one',
    me: { user: { id: 1, departmentId: 10, globalScope: true, routes: [] } },
  }
  const context = vm.createContext({
    queryPath,
    errorStatus,
    ref: (value) => ({ value }),
    computed: (read) => ({
      get value() {
        return read()
      },
    }),
    onMounted() {},
    onUnmounted: (fn) => {
      unmount = fn
    },
    api,
    session,
    canRoute: () => true,
    notify() {},
    refreshSession: async () => {},
    errorText,
    organizationRows,
    canOpenWorkspace,
    workspaceNavigation,
    RequestGeneration,
    URLSearchParams,
  })
  const source = loadScript(new URL(`../src/pages/${name}.vue`, import.meta.url))
  vm.runInContext(source, context)
  return {
    run: (code) => vm.runInContext(code, context),
    session,
    unmount: () => unmount(),
  }
}

export { workspace }
