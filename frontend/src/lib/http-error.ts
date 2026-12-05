/** HTTP 拒绝携带后端错误码和请求号，其他异常保留原始消息。 */
export class HttpError extends Error {
  status: number
  code: string
  requestId: string

  constructor(message: string, status: number, code: string, requestId: string) {
    super(message)
    this.name = 'HttpError'
    this.status = status
    this.code = code
    this.requestId = requestId
  }
}

/** 将对象缩小为可安全读取字段的记录。 */
export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}

/** 读取 HTTP 状态码，兼容普通异常和测试替身。 */
export function errorStatus(error: unknown) {
  return isRecord(error) && typeof error.status === 'number' ? error.status : undefined
}

/** 仅返回合法的字符串错误字段。 */
export function errorField(error: unknown, key: 'message' | 'code' | 'requestId'): string {
  return isRecord(error) && typeof error[key] === 'string' ? error[key] : ''
}

/** 生成可向用户展示的错误消息。 */
export function errorMessage(error: unknown) {
  return errorField(error, 'message') || '操作失败，请重试。'
}
