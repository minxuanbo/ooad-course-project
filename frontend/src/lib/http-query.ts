import type { GetPath, GetQuery, QueryPath } from '../types/contracts'

/** 序列化查询参数，保留零和 false，省略未填写的字段。 */
export function queryString(query: Record<string, string | number | boolean | undefined>) {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined) params.set(key, String(value))
  }
  return params.toString()
}

/** 根据 OpenAPI 查询字段构造 GET 路径，保留原路径供客户端推导响应。 */
export function queryPath<Path extends GetPath>(path: Path, query: NoInfer<GetQuery<Path>>): QueryPath<Path> {
  return `${path}?${queryString(query)}` as QueryPath<Path>
}
