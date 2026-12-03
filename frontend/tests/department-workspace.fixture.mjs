import vm from 'node:vm'
import { readFileSync } from 'node:fs'
import {
  organizationRows,
  RequestGeneration,
  errorText,
} from '../src/lib/presentation.js'
import {
  canOpenWorkspace, overviewWorkspace, suspendedWorkspaceKey, workspaceNavigation,
} from '../src/lib/workspaces.js'

/** 运行真实部门页面脚本，用受控响应验证选中节点与授权变化，避免复制页面算法。 */
function workspace(api, canRoute = () => true) {
  let unmount
  const session = { token: 'one', me: { user: { id: 1, departmentId: 10 } } }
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
    session,
    canRoute,
    notify() {},
    organizationRows,
    RequestGeneration,
    errorText,
  })
  const source = readFileSync(new URL('../src/pages/Departments.vue', import.meta.url), 'utf8')
    .match(/<script setup>([\s\S]*?)<\/script>/)[1]
    .replace(/^import .*$/gm, '')
  vm.runInContext(source, context)
  return { run: (code) => vm.runInContext(code, context), session, unmount: () => unmount() }
}

const departments = [
  {
    id: 10,
    parentId: null,
    name: '分公司',
    type: 'COMPANY',
    directUsers: 3,
    totalUsers: 8,
    canCreate: true,
    canEdit: false,
    canDelete: false,
  },
  {
    id: 11,
    parentId: 10,
    name: '工程部',
    type: 'DEPARTMENT',
    directUsers: 2,
    totalUsers: 5,
    canCreate: true,
    canEdit: true,
    canDelete: false,
  },
  {
    id: 12,
    parentId: 11,
    name: '滨江项目',
    type: 'PROJECT',
    directUsers: 3,
    totalUsers: 3,
    canCreate: false,
    canEdit: true,
    canDelete: false,
  },
  {
    id: 13,
    parentId: 10,
    name: '空部门',
    type: 'DEPARTMENT',
    directUsers: 0,
    totalUsers: 0,
    canCreate: true,
    canEdit: true,
    canDelete: true,
  },
]

/** 运行正式外壳的导航计算，检查分组随能力移除，不使用角色名称决定入口。 */
function navigation(permissions, globalScope) {
  const allowed = new Set(permissions)
  const context = vm.createContext({
    ref: (value) => ({ value }),
    provide() {},
    computed: (read) => ({
      get value() {
        return read()
      },
    }),
    watch() {},
    useRoute: () => ({ path: '/departments', meta: {} }),
    useRouter: () => ({}),
    session: {},
    canRoute: (method, path, global) => allowed.has(path) && (!global || globalScope),
    canOpenWorkspace,
    overviewWorkspace,
    suspendedWorkspaceKey,
    workspaceNavigation,
  })
  const source = readFileSync(new URL('../src/App.vue', import.meta.url), 'utf8')
    .match(/<script setup>([\s\S]*?)<\/script>/)[1]
    .replace(/^import .*$/gm, '')
  vm.runInContext(source, context)
  return vm.runInContext('navGroups.value', context)
}

export { workspace, departments, navigation }
