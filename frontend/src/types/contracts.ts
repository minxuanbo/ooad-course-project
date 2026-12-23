import type { components, paths } from './openapi'

export type Schema<Name extends keyof components['schemas']> = components['schemas'][Name]
export type Department = Schema<'DepartmentVO'>
export type PermissionNode = Schema<'PermissionTreeVO'>
export type User = Schema<'UserVO'>
export type Role = Schema<'RoleVO'>
export type System = Schema<'SystemVO'>
export type ApiResource = Schema<'ApiVO'>
export type Identity = Schema<'IdentityVO'>
export type Session = {
  token: string
  me: Schema<'MeVO'> | null
  notice: string
  authorizationUnavailable: boolean
}

export type HttpMethod = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
export type CanRoute = (method: HttpMethod, template: string, global?: boolean) => boolean
type LocalPath<Path> = Path extends `/api${infer Local}` ? Local : never
export type ApiPath = LocalPath<keyof paths>
declare const queryBasePath: unique symbol
export type QueryPath<Path extends ApiPath> = string & { readonly [queryBasePath]: Path }
export type RequestPath = ApiPath | QueryPath<ApiPath>
type BasePath<Path> = Path extends ApiPath ? Path : Path extends QueryPath<infer Base> ? Base : never
type Endpoints<Base extends ApiPath> =
  `/api${Base}` extends infer Key ? Key extends keyof paths ? paths[Key] : never : never
type UnsupportedPath<Path extends RequestPath, Method extends HttpMethod> =
  Path extends RequestPath
    ? Path extends QueryPath<ApiPath>
      ? Method extends 'GET' ? never : Path
      : [Operation<Path, Method>] extends [never] ? Path : never
    : never

/** 动态路径集合只能调用其中每条路径都支持的方法。 */
export type ApiMethod<Path extends RequestPath> = {
  [Method in HttpMethod]: [UnsupportedPath<Path, Method>] extends [never] ? Method : never
}[HttpMethod]
export type GetPath = {
  [Path in ApiPath]: [Operation<Path, 'GET'>] extends [never] ? never : Path
}[ApiPath]
type Operation<Path extends RequestPath, Method extends HttpMethod> =
  NonNullable<Endpoints<BasePath<Path>>[Lowercase<Method> & keyof Endpoints<BasePath<Path>>]>
type JsonContent<Value> = Value extends { content: { 'application/json': infer Json } } ? Json : never
type Data<Value> = JsonContent<Value> extends infer Envelope
  ? Envelope extends { data: infer Result } ? Result : never
  : never
type Download<Value> =
  Value extends { content: { 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet': unknown } }
    ? Blob : never
type SuccessfulData<Responses> = Data<Responses[200 & keyof Responses]>
  | Download<Responses[200 & keyof Responses]>
  | Data<Responses[201 & keyof Responses]>
  | (204 extends keyof Responses ? null : never)
type OperationData<Endpoint> =
  Endpoint extends { responses: infer Responses } ? SuccessfulData<Responses> : never
export type ApiData<Path extends RequestPath, Method extends HttpMethod> = OperationData<Operation<Path, Method>>

type QueryParameters<Endpoint> =
  Endpoint extends { parameters: { query?: infer Query } } ? NonNullable<Query> : never
export type GetQuery<Path extends GetPath> = QueryParameters<Operation<Path, 'GET'>>
type BodyContent<Body> =
  Body extends { content: { 'multipart/form-data': unknown } } ? FormData : JsonContent<Body>
type ApiBody<Path extends RequestPath, Method extends HttpMethod> =
  Operation<Path, Method> extends { requestBody: infer Body } ? BodyContent<Body> : never
type BodyArguments<Path extends RequestPath, Method extends HttpMethod> =
  [ApiBody<Path, Method>] extends [never] ? [] : [body: ApiBody<Path, Method>]
type BodyForOperation<Path extends RequestPath, Method extends HttpMethod> =
  Path extends RequestPath
    ? Method extends HttpMethod ? (args: BodyArguments<Path, Method>) => void : never
    : never

/** 动态调用的请求体必须满足所有可能的操作。 */
export type RequestBody<Path extends RequestPath, Method extends HttpMethod> =
  BodyForOperation<Path, Method> extends (args: infer Args extends unknown[]) => void ? Args : never
