import vm from 'node:vm'
import { loadScript } from './script.mjs'
import { HttpError, errorField, errorStatus, isRecord } from '../../src/lib/http-error.ts'

/** 在隔离上下文执行真实HTTP客户端；测试只提供响应及初始身份，不复制能力计算逻辑。 */
export function createApiClient(fetch, token = 'current') {
  const context = vm.createContext({
    HttpError, errorField, errorStatus, isRecord,
    reactive: (value) => value,
    sessionStorage: { getItem: () => token, setItem() {}, removeItem() {} },
    fetch,
    AbortSignal, FormData,
    setTimeout,
    clearTimeout,
  })
  vm.runInContext(
    loadScript(new URL('../../src/api.ts', import.meta.url)),
    context,
  )
  return (code) => vm.runInContext(code, context)
}
