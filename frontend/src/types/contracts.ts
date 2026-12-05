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
export type RequestPath = ApiPath | `${ApiPath}?${string}`
type WithoutQuery<Path> = Path extends `${infer Base}?${string}` ? Base : Path
type Endpoints<Path extends RequestPath> = paths[`/api${WithoutQuery<Path>}` & keyof paths]
export type ApiMethod<Path extends RequestPath> = {
  [Method in HttpMethod]: Lowercase<Method> extends keyof Endpoints<Path>
    ? NonNullable<Endpoints<Path>[Lowercase<Method>]> extends never ? never : Method
    : never
}[HttpMethod]
export type GetPath = {
  [Path in ApiPath]: 'GET' extends ApiMethod<Path> ? Path : never
}[ApiPath]
type Operation<Path extends RequestPath, Method extends HttpMethod> =
  NonNullable<Endpoints<Path>[Lowercase<Method> & keyof Endpoints<Path>]>
type JsonContent<Value> = Value extends { content: { 'application/json': infer Json } } ? Json : never
type Data<Value> = JsonContent<Value> extends infer Envelope
  ? Envelope extends { data: infer Result } ? Result : never
  : never
type SuccessfulData<Responses> = Data<Responses[200 & keyof Responses]>
  | Data<Responses[201 & keyof Responses]>
  | (204 extends keyof Responses ? null : never)
export type ApiData<Path extends RequestPath, Method extends HttpMethod> =
  Operation<Path, Method> extends { responses: infer Responses } ? SuccessfulData<Responses> : never
type ApiBody<Path extends RequestPath, Method extends HttpMethod> =
  Operation<Path, Method> extends { requestBody: infer Body } ? JsonContent<Body> : never
export type RequestBody<Path extends RequestPath, Method extends HttpMethod> =
  [ApiBody<Path, Method>] extends [never] ? [] : [body: ApiBody<Path, Method>]
