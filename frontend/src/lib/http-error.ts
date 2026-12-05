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

export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}

export function errorStatus(error: unknown) {
  return isRecord(error) && typeof error.status === 'number' ? error.status : undefined
}

export function errorField(error: unknown, key: 'message' | 'code' | 'requestId'): string {
  return isRecord(error) && typeof error[key] === 'string' ? error[key] : ''
}

export function errorMessage(error: unknown) {
  return errorField(error, 'message') || '操作失败，请重试。'
}
