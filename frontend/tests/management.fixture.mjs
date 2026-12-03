import vm from 'node:vm'
import { readFileSync } from 'node:fs'
import { RequestGeneration, errorText } from '../src/lib/presentation.js'
import { flattenPermissions, permissionKind, permissionRows } from '../src/lib/permission-tree.js'

function editor(api, props = {}) {
  let unmount
  const calls = []
  const context = vm.createContext({
    ref: (value) => ({ value }),
    computed: (read) => ({
      get value() {
        return read()
      },
    }),
    defineProps: () => ({
      kind: 'permissions',
      readPath: '/roles/1/permissions',
      savePath: '/roles/1/permissions',
      readonly: false,
      ...props,
    }),
    defineEmits:
      () =>
      (...args) =>
        calls.push(args),
    onMounted() {},
    onUnmounted: (fn) => {
      unmount = fn
    },
    api,
    canRoute: () => true,
    notify() {},
    errorText,
    flattenPermissions,
    permissionKind,
    permissionRows,
    RequestGeneration,
    URLSearchParams,
    window: { confirm: () => true },
  })
  const source = readFileSync(
    new URL('../src/components/CollectionEditor.vue', import.meta.url),
    'utf8',
  )
    .match(/<script setup>([\s\S]*?)<\/script>/)[1]
    .replace(/^import .*$/gm, '')
  vm.runInContext(source, context)
  return { run: (code) => vm.runInContext(code, context), unmount: () => unmount(), calls }
}

export { editor }
