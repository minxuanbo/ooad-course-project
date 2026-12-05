import { readFile, writeFile } from 'node:fs/promises'
import openapiTS, { astToString } from 'openapi-typescript'

const document = JSON.parse(await readFile(new URL('../../api/openapi.json', import.meta.url), 'utf8'))
const schemas = document.components.schemas

/**
 * 生成器会把含同级 properties 的 anyOf 展开成宽松联合。
 * 生成前将共有字段和必填项下沉到每个分支，保留原始接口文件。
 */
for (const name of ['RolePatchDTO', 'PermissionPatchDTO', 'OnboardingCompleteDTO', 'DepartmentRenameDTO']) {
  const { type, properties, required = [], anyOf, oneOf, additionalProperties, ...metadata } = schemas[name]
  const branches = anyOf ?? oneOf
  schemas[name] = {
    ...metadata,
    [anyOf ? 'anyOf' : 'oneOf']: branches.map(branch => {
      // 部门重命名与角色可用关系互斥，每项 not 均禁止一个字段出现。
      const forbidden = branch.not?.anyOf ?? (branch.not ? [branch.not] : [])
      return {
        type,
        additionalProperties,
        properties: {
          ...properties,
          ...branch.properties,
          ...Object.fromEntries(forbidden.map(rule => [rule.required[0], false])),
        },
        required: [...required, ...branch.required],
      }
    }),
  }
}

const ast = await openapiTS(document, {
  defaultNonNullable: false,
  pathParamsAsTypes: true,
})
const generated = '/** 由 npm run generate:types 从 OpenAPI 生成。 */\n\n' + astToString(ast)
const output = new URL('../src/types/openapi.d.ts', import.meta.url)
if (process.argv.includes('--check')) {
  const current = await readFile(output, 'utf8')
  if (current.replaceAll('\r\n', '\n') !== generated) {
    throw Error('OpenAPI 类型声明已过期，请运行 npm run generate:types。')
  }
} else {
  await writeFile(output, generated)
}
