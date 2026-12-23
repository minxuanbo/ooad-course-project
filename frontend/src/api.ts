import { reactive } from 'vue'
import { HttpError, errorField, errorStatus, isRecord } from './lib/http-error.ts'
import type { ApiData, ApiMethod, GetPath, HttpMethod, QueryPath, RequestBody, RequestPath, Session } from './types/contracts'
export const session = reactive<Session>({
  token: sessionStorage.getItem('rbacToken') || '',
  me: null,
  notice: '',
  authorizationUnavailable: false,
})
let noticeTimer: ReturnType<typeof setTimeout> | undefined
let refreshVersion = 0
export function notify(message: string) {
  session.notice = message
  clearTimeout(noticeTimer)
  noticeTimer = setTimeout(clearNotice, 6000)
}
function clearNotice() {
  session.notice = ''
}
export function setToken(token: string) {
  if (session.token !== token) {
    ++refreshVersion
    session.me = null
    session.authorizationUnavailable = false
  }
  session.token = token
  if (token) sessionStorage.setItem('rbacToken', token)
  else {
    sessionStorage.removeItem('rbacToken')
    session.me = null
  }
}
export function api<const Path extends GetPath | QueryPath<GetPath>>(path: Path): Promise<ApiData<NoInfer<Path>, 'GET'>>
export function api<const Path extends RequestPath, const Method extends ApiMethod<NoInfer<Path>>>(
  path: Path,
  method: Method,
  ...body: RequestBody<NoInfer<Path>, NoInfer<Method>>
): Promise<ApiData<NoInfer<Path>, NoInfer<Method>>>
export async function api(path: string, method: HttpMethod = 'GET', body?: unknown): Promise<unknown> {
  const requestToken = session.token
  const upload = body !== undefined && body instanceof FormData
  const confirming = path === '/users/import/confirm'
  let response: Response
  try {
    response = await fetch('/api' + path, {
      method,
      cache: 'no-store',
      headers: {
        // 浏览器会为分段上传写入与请求体匹配的边界。
        ...(upload ? {} : { 'Content-Type': 'application/json' }),
        Authorization: 'Bearer ' + requestToken,
      },
      body: upload ? body : JSON.stringify(body),
      signal: AbortSignal.timeout(confirming ? 300000 : 20000),
    })
  } catch {
    if (confirming) throw Error('未收到导入结果，请先查询员工是否已创建，避免重复导入。')
    throw Error('无法连接服务，请检查后端服务及网络。')
  }
  if (response.ok && path === '/users/import/template') {
    const media = response.headers.get('content-type')?.split(';')[0]
    if (media !== 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet') {
      throw Error('未收到 Excel 模板，请稍后重试。')
    }
    const file = await response.blob()
    if (session.token !== requestToken) throw Error('登录身份已改变，请重新加载。')
    return file
  }
  const text = await response.text()
  let data: unknown = null
  if (text) {
    try {
      data = JSON.parse(text)
    } catch {
      throw Error('接口响应异常，请检查 API 代理配置。')
    }
  }
  if (!response.ok) {
    if (response.status === 401 && !['/auth/login', '/me'].includes(path) && session.token === requestToken) {
      setToken('')
      notify('登录已失效或账号已停用，请重新登录。')
    }
    const error = new HttpError(
      errorField(data, 'message') || '请求失败：' + response.status,
      response.status,
      errorField(data, 'code') || 'HTTP_ERROR',
      errorField(data, 'requestId'),
      isRecord(data) ? data.data : undefined,
    )
    if (
      response.status === 403 &&
      requestToken &&
      session.token === requestToken &&
      !['/auth/login', '/me'].includes(path)
    ) {
      try {
        await refreshSession()
      } catch {
        // refreshSession按代次关闭失效能力；保留原403，不能覆盖较新的刷新结果。
      }
    }
    throw error
  }
  if (session.token !== requestToken) throw Error('登录身份已改变，请重新加载。')
  if (response.status === 204) return null
  if (!isRecord(data) || data.code !== 'OK' || !Object.hasOwn(data, 'data')) throw Error('接口响应格式不符合约定。')
  return data.data
}
/** 刷新失败时暂停使用已有能力，确认准入失效时清理会话。 */
export async function refreshSession() {
  const token = session.token
  const version = ++refreshVersion
  try {
    const me = await api('/me')
    if (session.token === token && version === refreshVersion) {
      session.me = me
      session.authorizationUnavailable = false
    }
    return me
  } catch (error) {
    if (session.token === token && version === refreshVersion) {
      const status = errorStatus(error)
      if (status === 401 || (status === 403 && errorField(error, 'code') === 'MANAGEMENT_ACCESS_DENIED')) {
        setToken('')
        notify(errorField(error, 'message'))
      } else if (session.me) {
        session.authorizationUnavailable = true
      }
    }
    throw error
  }
}
/** 页面入口及按钮按服务端实际API能力显示，角色名和职位不参与判断。 */
export function canRoute(method: HttpMethod, path: string, global = false): boolean {
  return (
    !!session.me &&
    !session.authorizationUnavailable &&
    (!global || session.me.user.globalScope === true) &&
    (session.me.user.routes?.some((item) => item.method === method && item.path === '/api' + path) ?? false)
  )
}
