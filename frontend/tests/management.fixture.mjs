import { queryPath } from '../src/lib/http-query.ts'
import { errorField, errorStatus } from '../src/lib/http-error.ts'
import { loadScript } from './helpers/script.mjs'
import vm from 'node:vm'
import { RequestGeneration, errorText } from '../src/lib/presentation.ts'
import { directorySystemCode, menuReadParents, permissionDirectory, permissionKind, permissionRows } from '../src/lib/permission-tree.ts'

function editor(api, props = {}) {
  let unmount
  const calls = []
  const context = vm.createContext({
    queryPath,
    errorField, errorStatus,
    ref: (value) => ({ value }),
    computed: (read) => ({
      get value() {
        return read()
      },
    }),
    defineProps: () => ({
      kind: 'permissions',
      targetId: 1,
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
    directorySystemCode,
    menuReadParents,
    permissionDirectory,
    permissionKind,
    permissionRows,
    RequestGeneration,
    URLSearchParams,
    window: { confirm: () => true },
  })
  const source = loadScript(new URL('../src/components/CollectionEditor.vue', import.meta.url))
  vm.runInContext(source, context)
  return { run: (code) => vm.runInContext(code, context), unmount: () => unmount(), calls }
}

export { editor }
