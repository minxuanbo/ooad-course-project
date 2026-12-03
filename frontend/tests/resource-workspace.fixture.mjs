import vm from 'node:vm'
import { readFileSync } from 'node:fs'
import { RequestGeneration, errorText } from '../src/lib/presentation.js'
import { flattenPermissions, permissionRows, visiblePermissionRows } from '../src/lib/permission-tree.js'

/** 执行真实资源页面脚本，映射响应独立可控以检查切换节点和系统的晚响应。 */
function workspace(api, canRoute = () => true) {
  let unmount
  const session = { token: 'one', me: { user: { id: 1, departmentId: 10, globalScope: true } } }
  const context = vm.createContext({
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
    watch() {},
    api,
    canRoute,
    session,
    notify() {},
    refreshSession: async () => {},
    flattenPermissions,
    permissionRows,
    visiblePermissionRows,
    RequestGeneration,
    errorText,
    URLSearchParams,
  })
  const source = readFileSync(new URL('../src/pages/Resources.vue', import.meta.url), 'utf8')
    .match(/<script setup>([\s\S]*?)<\/script>/)[1]
    .replace(/^import .*$/gm, '')
  vm.runInContext(source, context)
  return { run: (code) => vm.runInContext(code, context), session, unmount: () => unmount() }
}

const roots = [
  {
    id: 1,
    systemId: 1,
    parentId: null,
    name: '人员管理',
    code: 'menu',
    type: 'MENU',
    enabled: true,
    children: [
      {
        id: 2,
        systemId: 1,
        parentId: 1,
        name: '查询人员',
        code: 'read',
        type: 'BUTTON',
        enabled: true,
      },
    ],
  },
]

const catalog = (path) =>
  path === '/systems'
    ? [
        { id: 1, name: 'RBAC' },
        { id: 9, name: '课程' },
      ]
    : path.startsWith('/permissions/tree')
      ? structuredClone(roots)
      : null

export { workspace, roots, catalog }
